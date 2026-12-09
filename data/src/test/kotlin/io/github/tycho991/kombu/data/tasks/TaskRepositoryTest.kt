package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 2.3 of task-sync: choosing lists, offline edits, conflict resolution and status. */
@RunWith(RobolectricTestRunner::class)
class TaskRepositoryTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private var uids = 0
    private val repository = TaskRepository(database, taskClock) { "kombu-${++uids}" }

    private val einkauf = remote("einkauf", "Einkauf")
    private val todo = remote("todo", "To-do")
    private var online = true
    private val api = object : TaskListsApi {
        override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
            if (online) NextcloudResult.Success(listOf(einkauf, todo)) else offline()

        override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
            if (online) NextcloudResult.Success(remote(name.lowercase(), name)) else offline()

        private fun offline() = NextcloudResult.Failure(NextcloudError.Unreachable)
    }
    private val lists = TaskListRepository(database, api)

    @After
    fun close() {
        database.close()
    }

    private fun remote(path: String, name: String, writable: Boolean = true) = TaskList(
        "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
        name,
        null,
        "ctag",
        null,
        writable,
    )

    private suspend fun task(localId: Long): LocalTask = store.pending().plus(
        store.lists().flatMap { store.tasks(it.localId) },
    )
        .first { it.localId == localId }

    private fun summaryOf(task: LocalTask): String? = task.shown?.let { VTodo.parse(it)?.summary }

    // Choosing lists

    @Test
    fun choosingASharedListUsesOnlyThatList() = runTest {
        lists.choose(einkauf)
        lists.choose(einkauf)

        val available = (lists.availableLists() as NextcloudResult.Success).value

        assertEquals(listOf("Einkauf" to true, "To-do" to false), available.map { it.list.name to it.chosen })
        assertEquals(listOf(einkauf.href.toString()), lists.lists().first().map { it.href })
        assertNull(lists.lists().first().single().ctag)
    }

    @Test
    fun creatingAListUsesItAndOfflineCreatesNothing() = runTest {
        val created = lists.createList("Drogerie")
        online = false
        val offline = lists.createList("Baumarkt")

        assertEquals("Drogerie", (created as NextcloudResult.Success).value.name)
        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), offline)
        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), lists.availableLists())
        assertEquals(listOf("Drogerie"), lists.lists().first().map { it.name })
    }

    @Test
    fun stoppingToUseAListWithPendingChangesNeedsConfirmation() = runTest {
        val list = lists.choose(einkauf)
        val kept = lists.choose(todo)
        repository.create(list.localId, "Milch")
        repository.create(list.localId, "Brot")
        repository.create(kept.localId, "Steuer")

        assertEquals(StopResult.NeedsConfirmation(2), lists.stopUsing(list.localId))
        assertEquals(2, store.tasks(list.localId).size)
        assertEquals(StopResult.Stopped, lists.stopUsing(list.localId, confirmed = true))
        assertTrue(store.tasks(list.localId).isEmpty())
        assertEquals(listOf("To-do"), lists.lists().first().map { it.name })
        assertEquals(1, store.tasks(kept.localId).size)
    }

    @Test
    fun aListWithoutPendingChangesStopsAtOnce() = runTest {
        val list = lists.choose(einkauf)
        store.insert(synced(list.localId, "a", "Milch"))

        assertEquals(StopResult.Stopped, lists.stopUsing(list.localId))
        assertTrue(lists.lists().first().isEmpty())
    }

    // Offline edits

    @Test
    fun tickingOffIsStoredAtOnceAsAPendingChange() = runTest {
        val list = lists.choose(einkauf)
        val synced = checkNotNull(store.insert(synced(list.localId, "a", "Milch")))

        val result = repository.change(synced.localId, TaskEdit.Complete)

        val stored = task(synced.localId)
        assertEquals(EditResult.Done(synced.localId), result)
        assertEquals(TaskState.CHANGED, stored.state)
        assertEquals(TaskStatus.COMPLETED, VTodo.parse(checkNotNull(stored.local))?.status)
        assertEquals(synced.base, stored.base)
        assertEquals(taskClock.millis(), stored.localChangeAt)
        assertEquals(1L, store.localChangeSeq())
        assertTrue(repository.tasks(list.localId).first().single().let { it.local != null })
    }

    @Test
    fun aTaskCreatedAndDeletedOfflineLeavesNothing() = runTest {
        val list = lists.choose(einkauf)

        val created = repository.create(list.localId, "Brot", listOf("Bäcker")) as EditResult.Done
        val stored = task(created.localId)
        repository.delete(created.localId)

        assertEquals("${einkauf.href}kombu-1.ics", stored.href)
        assertEquals(listOf("Bäcker"), VTodo.parse(checkNotNull(stored.local))?.categories)
        assertTrue(store.tasks(list.localId).isEmpty())
        assertTrue(store.pending().isEmpty())
    }

    @Test
    fun editsOfACreatedTaskKeepItCreated() = runTest {
        val list = lists.choose(einkauf)
        val created = repository.create(list.localId, "Brot") as EditResult.Done

        repository.change(created.localId, TaskEdit.Rename("Vollkornbrot"))
        repository.change(created.localId, TaskEdit.SetCategories(listOf("Bäcker")))

        val stored = task(created.localId)
        assertEquals(TaskState.CREATED, stored.state)
        assertEquals("Vollkornbrot", summaryOf(stored))
        assertEquals(listOf("Bäcker"), VTodo.parse(checkNotNull(stored.local))?.categories)
    }

    @Test
    fun aQuantityIsCreatedSetAndClearedAndReachesTheItems() = runTest {
        val list = lists.choose(einkauf)
        val mehl = repository.create(list.localId, "Mehl", quantity = "500 g") as EditResult.Done
        val milch = checkNotNull(store.insert(synced(list.localId, "m", "Milch")))

        assertEquals("500 g", VTodo.parse(checkNotNull(task(mehl.localId).local))?.quantity)
        repository.change(milch.localId, TaskEdit.SetQuantity("2"))
        val items = repository.items(list.localId).first().associateBy { it.summary }
        assertEquals("500 g", items.getValue("Mehl").quantity)
        assertEquals("2", items.getValue("Milch").quantity)
        assertEquals(TaskState.CHANGED, task(milch.localId).state)

        repository.change(mehl.localId, TaskEdit.SetQuantity(null))

        assertNull(VTodo.parse(checkNotNull(task(mehl.localId).local))?.quantity)
        assertNull(repository.items(list.localId).first().single { it.summary == "Mehl" }.quantity)
        assertEquals("Mehl", summaryOf(task(mehl.localId)))
    }

    // Reusing a done item (task 2.1 of shopping-suggestions)

    @Test
    fun reusingADoneTaskReopensItWithTheTypedQuantityAndKeepsItsCategory() = runTest {
        val list = lists.choose(einkauf)
        val milch = checkNotNull(store.insert(synced(list.localId, "m", "Milch")))
        repository.change(milch.localId, TaskEdit.SetQuantity("2"))
        repository.change(milch.localId, TaskEdit.Complete)
        val changes = store.localChangeSeq()

        val result = repository.change(milch.localId, TaskEdit.Reuse(quantity = null, category = "Getränke"))

        assertEquals(EditResult.Done(milch.localId), result)
        assertEquals(changes + 1, store.localChangeSeq())
        val item = repository.items(list.localId).first().single()
        assertFalse(item.completed)
        assertNull(item.completedAt)
        assertNull(item.quantity)
        assertEquals(listOf("Kühlregal"), item.categories)
        assertEquals("Milch", item.summary)
        assertEquals(TaskState.CHANGED, task(milch.localId).state)
        assertEquals(TaskStatus.NEEDS_ACTION, VTodo.parse(checkNotNull(task(milch.localId).local))?.status)

        repository.change(milch.localId, TaskEdit.Complete)
        repository.change(milch.localId, TaskEdit.Reuse(quantity = "1 kg", category = null))

        assertEquals("1 kg", repository.items(list.localId).first().single().quantity)
    }

    @Test
    fun reusingFillsAMissingCategoryOnly() = runTest {
        val list = lists.choose(einkauf)
        val batterien = repository.create(list.localId, "Batterien") as EditResult.Done
        val seife = repository.create(list.localId, "Seife") as EditResult.Done
        listOf(batterien, seife).forEach { repository.change(it.localId, TaskEdit.Complete) }

        repository.change(batterien.localId, TaskEdit.Reuse(quantity = "4", category = "Haushalt"))
        repository.change(seife.localId, TaskEdit.Reuse(quantity = null, category = null))

        val items = repository.items(list.localId).first().associateBy { it.summary }
        assertEquals(listOf("Haushalt"), items.getValue("Batterien").categories)
        assertEquals("4", items.getValue("Batterien").quantity)
        assertEquals(emptyList<String>(), items.getValue("Seife").categories)
        assertFalse(items.getValue("Seife").completed)
        assertEquals(TaskState.CREATED, task(batterien.localId).state)
    }

    @Test
    fun reusingIsRefusedInReadOnlyListsAndDuringConflicts() = runTest {
        val readOnly = lists.choose(remote("geteilt", "Geteilt", writable = false))
        val list = lists.choose(einkauf)
        val shared = checkNotNull(store.insert(synced(readOnly.localId, "s", "Spülmittel")))
        val conflict = checkNotNull(store.insert(conflict(list.localId, TaskConflict.BOTH_CHANGED)))
        val reuse = TaskEdit.Reuse(quantity = "2", category = "Haushalt")

        assertEquals(EditResult.ReadOnly, repository.change(shared.localId, reuse))
        assertEquals(EditResult.InConflict, repository.change(conflict.localId, reuse))
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun itemsOfEveryListSpanTheListsWithoutDeletedOrUnreadableRows() = runTest {
        val list = lists.choose(einkauf)
        val other = lists.choose(todo)
        everyState(list.localId).forEach { store.insert(it) }
        store.insert(synced(list.localId, "u", "x").copy(base = "kaputt"))
        store.insert(synced(other.localId, "b", "Batterien"))

        val items = repository.items(null).first()

        assertEquals(
            setOf("Brot", "Eier", "Milch", "Bergkäse", "Basmati", "Batterien"),
            items.map { it.summary }.toSet(),
        )
        assertEquals(other.localId, items.single { it.summary == "Batterien" }.listId)
        assertEquals(listOf("Kühlregal"), items.single { it.summary == "Batterien" }.categories)
    }

    @Test
    fun deletingASyncedTaskWaitsForTheSync() = runTest {
        val list = lists.choose(einkauf)
        val synced = checkNotNull(store.insert(synced(list.localId, "a", "Milch")))
        repository.change(synced.localId, TaskEdit.Complete)
        repository.change(synced.localId, TaskEdit.Reopen)

        repository.delete(synced.localId)

        val stored = task(synced.localId)
        assertEquals(TaskState.DELETED, stored.state)
        assertNull(stored.local)
        assertTrue(repository.tasks(list.localId).first().isEmpty())
        assertEquals(EditResult.NotFound, repository.change(synced.localId, TaskEdit.Complete))
        assertEquals(EditResult.NotFound, repository.delete(synced.localId))
    }

    @Test
    fun editsAreRefusedInReadOnlyAndGoneListsAndDuringConflicts() = runTest {
        val readOnly = lists.choose(remote("geteilt", "Geteilt", writable = false))
        val gone = lists.choose(todo).let { list ->
            list.copy(state = TaskListState.GONE).also { store.replaceList(list, it) }
        }
        val list = lists.choose(einkauf)
        val shared = checkNotNull(store.insert(synced(readOnly.localId, "s", "Spülmittel")))
        val conflict = checkNotNull(store.insert(conflict(list.localId, TaskConflict.BOTH_CHANGED)))
        val unreadable = checkNotNull(store.insert(synced(list.localId, "u", "x").copy(base = "kaputt")))

        assertEquals(EditResult.ReadOnly, repository.create(readOnly.localId, "Seife"))
        assertEquals(EditResult.ReadOnly, repository.change(shared.localId, TaskEdit.Complete))
        assertEquals(EditResult.ReadOnly, repository.delete(shared.localId))
        assertEquals(EditResult.ListGone, repository.create(gone.localId, "Steuer"))
        assertEquals(EditResult.InConflict, repository.change(conflict.localId, TaskEdit.Complete))
        assertEquals(EditResult.NotFound, repository.change(unreadable.localId, TaskEdit.Complete))
        assertEquals(EditResult.NotFound, repository.create(999, "Nichts"))
        assertEquals(EditResult.NotFound, repository.change(999, TaskEdit.Complete))
        assertEquals(EditResult.NotFound, repository.delete(999))
        assertEquals(0L, store.localChangeSeq())
    }

    // Several edits in one write (task 1.1 of atomic-item-edits)

    @Test
    fun severalEditsInOneCallAreStoredAsOneChange() = runTest {
        val list = lists.choose(einkauf)
        val milch = checkNotNull(store.insert(synced(list.localId, "m", "Milch")))

        val result = repository.change(
            milch.localId,
            TaskEdit.Rename("Hafermilch"),
            TaskEdit.SetCategories(emptyList()),
            TaskEdit.SetQuantity("2"),
        )

        val stored = task(milch.localId)
        val todo = checkNotNull(VTodo.parse(checkNotNull(stored.local)))
        assertEquals(EditResult.Done(milch.localId), result)
        assertEquals(TaskState.CHANGED, stored.state)
        assertEquals("Hafermilch", todo.summary)
        assertEquals(emptyList<String>(), todo.categories)
        assertEquals("2", todo.quantity)
        assertEquals(1L, store.localChangeSeq())
    }

    @Test
    fun aRefusedCallWithSeveralEditsStoresNone() = runTest {
        val readOnly = lists.choose(remote("geteilt", "Geteilt", writable = false))
        val gone = lists.choose(todo).let { list ->
            list.copy(state = TaskListState.GONE).also { store.replaceList(list, it) }
        }
        val list = lists.choose(einkauf)
        val shared = checkNotNull(store.insert(synced(readOnly.localId, "s", "Spülmittel")))
        val away = checkNotNull(store.insert(synced(gone.localId, "g", "Steuer")))
        val conflict = checkNotNull(store.insert(conflict(list.localId, TaskConflict.BOTH_CHANGED)))
        val edits = arrayOf(TaskEdit.Rename("Neu"), TaskEdit.SetCategories(listOf("X")), TaskEdit.SetQuantity("3"))

        assertEquals(EditResult.ReadOnly, repository.change(shared.localId, *edits))
        assertEquals(EditResult.ListGone, repository.change(away.localId, *edits))
        assertEquals(EditResult.InConflict, repository.change(conflict.localId, *edits))

        assertEquals(shared, task(shared.localId))
        assertEquals(away, task(away.localId))
        assertEquals(conflict, task(conflict.localId))
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun aCallWithoutEditsWritesNothing() = runTest {
        val list = lists.choose(einkauf)
        val milch = checkNotNull(store.insert(synced(list.localId, "m", "Milch")))

        assertEquals(EditResult.Done(milch.localId), repository.change(milch.localId))

        assertEquals(milch, task(milch.localId))
        assertEquals(0L, store.localChangeSeq())
    }

    // Renaming and removing a category in a whole list (task 2.1 of item-details-redesign)

    private fun categorized(listId: Long, uid: String, vararg categories: String, done: Boolean = false): LocalTask {
        val todo = VTodo.new(uid, uid, taskClock).apply {
            this.categories = categories.toList()
            if (done) complete()
        }
        return synced(listId, uid, uid).copy(base = todo.toIcs())
    }

    private suspend fun categoriesOf(localId: Long): List<String> =
        checkNotNull(VTodo.parse(checkNotNull(task(localId).shown))).categories

    @Test
    fun renamingChangesOpenAndDoneTasksIgnoringCaseEachAsAChange() = runTest {
        val list = lists.choose(einkauf)
        val open = checkNotNull(store.insert(categorized(list.localId, "a", "Kasse")))
        val done = checkNotNull(store.insert(categorized(list.localId, "b", "kasse", done = true)))
        val second = checkNotNull(store.insert(categorized(list.localId, "c", "Getränke", "KASSE")))
        val other = checkNotNull(store.insert(categorized(list.localId, "d", "Kühlregal")))
        val new = categorized(list.localId, "e", "Kasse")
        val created = checkNotNull(
            store.insert(new.copy(local = new.base, base = null, baseEtag = null, state = TaskState.CREATED)),
        )

        val result = repository.renameCategory(list.localId, "Kasse", "An der Kasse")

        assertEquals(CategoryEditResult.Done(changed = 4, leftOut = 0), result)
        assertEquals(listOf("An der Kasse"), categoriesOf(open.localId))
        assertEquals(listOf("An der Kasse"), categoriesOf(done.localId))
        assertEquals(listOf("Getränke", "An der Kasse"), categoriesOf(second.localId))
        assertEquals(other, task(other.localId))
        assertEquals(TaskState.CHANGED, task(open.localId).state)
        assertEquals(TaskState.CREATED, task(created.localId).state)
        assertEquals(1L, store.localChangeSeq())
    }

    @Test
    fun renamingToAnExistingCategoryMergesWithoutDuplicates() = runTest {
        val list = lists.choose(einkauf)
        val both = checkNotNull(store.insert(categorized(list.localId, "a", "Kasse", "Baumarkt")))

        repository.renameCategory(list.localId, "Baumarkt", "kasse")

        assertEquals(listOf("Kasse"), categoriesOf(both.localId))
    }

    @Test
    fun removingDropsTheCategory() = runTest {
        val list = lists.choose(einkauf)
        val only = checkNotNull(store.insert(categorized(list.localId, "a", "Baumarkt")))
        val two = checkNotNull(store.insert(categorized(list.localId, "b", "Baumarkt", "Kasse")))

        val result = repository.renameCategory(list.localId, "baumarkt", null)

        assertEquals(CategoryEditResult.Done(changed = 2, leftOut = 0), result)
        assertEquals(emptyList<String>(), categoriesOf(only.localId))
        assertEquals(listOf("Kasse"), categoriesOf(two.localId))
    }

    @Test
    fun tasksInConflictKeepTheCategoryAndAreCountedAsLeftOut() = runTest {
        val list = lists.choose(einkauf)
        val renamed = checkNotNull(store.insert(categorized(list.localId, "a", "Kühlregal")))
        val conflict = checkNotNull(store.insert(conflict(list.localId, TaskConflict.BOTH_CHANGED)))

        val result = repository.renameCategory(list.localId, "Kühlregal", "Kühlung")

        assertEquals(CategoryEditResult.Done(changed = 1, leftOut = 1), result)
        assertEquals(listOf("Kühlung"), categoriesOf(renamed.localId))
        assertEquals(conflict, task(conflict.localId))
    }

    @Test
    fun aListWithoutTheCategoryChangesNothing() = runTest {
        val list = lists.choose(einkauf)
        checkNotNull(store.insert(categorized(list.localId, "a", "Kühlregal")))

        assertEquals(
            CategoryEditResult.Done(changed = 0, leftOut = 0),
            repository.renameCategory(list.localId, "X", "Y"),
        )
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun readOnlyAndGoneListsAreRefusedWithoutWriting() = runTest {
        val readOnly = lists.choose(remote("geteilt", "Geteilt", writable = false))
        val gone = lists.choose(todo).let { list ->
            list.copy(state = TaskListState.GONE).also { store.replaceList(list, it) }
        }
        val shared = checkNotNull(store.insert(categorized(readOnly.localId, "a", "Kasse")))

        assertEquals(
            CategoryEditResult.Refused(EditResult.ReadOnly),
            repository.renameCategory(readOnly.localId, "Kasse", "Neu"),
        )
        assertEquals(
            CategoryEditResult.Refused(EditResult.ListGone),
            repository.renameCategory(gone.localId, "Kasse", null),
        )
        assertEquals(CategoryEditResult.Refused(EditResult.ListGone), repository.renameCategory(999, "Kasse", null))
        assertEquals(shared, task(shared.localId))
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun replacedCategoryKeepsTheFirstOfTwoAfterAMerge() {
        assertEquals(listOf("A", "B"), replacedCategory(listOf("A", "x", "B", "a"), "X", "a"))
        assertTrue(sameCategory("Kühlregal", "KÜHLREGAL"))
        assertFalse(sameCategory("Kasse", "Kassen"))
        // Another client may have written spaces around a category (review finding of item-details-redesign).
        assertTrue(sameCategory("Kasse ", " kasse"))
        assertEquals(listOf("Checkout", "B"), replacedCategory(listOf(" Kasse ", "B", "kasse"), "Kasse", "Checkout"))
    }

    // Conflicts

    private fun conflict(listId: Long, kind: TaskConflict, serverGone: Boolean = false): LocalTask {
        val base = synced(listId, "k", "Milch")
        return base.copy(
            local = if (kind == TaskConflict.CHANGED_ON_SERVER_DELETED_HERE) null else ics("k", "Vollmilch"),
            state = TaskState.CONFLICT,
            conflict = kind,
            server = if (serverGone || kind == TaskConflict.DELETED_ON_SERVER) null else ics("k", "Hafermilch"),
            serverEtag = if (serverGone || kind == TaskConflict.DELETED_ON_SERVER) null else "\"k-2\"",
        )
    }

    private suspend fun resolve(kind: TaskConflict, choice: Resolution, serverGone: Boolean = false): LocalTask? {
        val list = store.lists().firstOrNull() ?: lists.choose(einkauf)
        val seen = checkNotNull(store.insert(conflict(list.localId, kind, serverGone)))
        assertTrue(repository.resolve(seen, choice))
        return store.tasks(list.localId).singleOrNull()?.also { store.remove(it) }
    }

    @Test
    fun keepingMineBasesTheChangeOnTheServerVersionSeen() = runTest {
        val kept = checkNotNull(resolve(TaskConflict.BOTH_CHANGED, Resolution.KEEP_MINE))

        assertEquals(TaskState.CHANGED, kept.state)
        assertEquals("Vollmilch", summaryOf(kept))
        assertEquals("\"k-2\"", kept.baseEtag)
        assertEquals("Hafermilch", kept.base?.let { VTodo.parse(it)?.summary })
        assertNull(kept.conflict)
        assertNull(kept.server)
    }

    @Test
    fun everyRowOfTheResolutionTable() = runTest {
        val takeBoth = checkNotNull(resolve(TaskConflict.BOTH_CHANGED, Resolution.TAKE_SERVER))
        assertEquals(TaskState.SYNCED to "Hafermilch", takeBoth.state to summaryOf(takeBoth))

        val keepDeleted = checkNotNull(resolve(TaskConflict.DELETED_ON_SERVER, Resolution.KEEP_MINE))
        assertEquals(TaskState.CREATED, keepDeleted.state)
        assertNull(keepDeleted.base)
        assertNull(keepDeleted.baseEtag)
        assertEquals("Vollmilch", summaryOf(keepDeleted))
        assertNull(resolve(TaskConflict.DELETED_ON_SERVER, Resolution.TAKE_SERVER))

        val keepDeletion = checkNotNull(resolve(TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, Resolution.KEEP_MINE))
        assertEquals(TaskState.DELETED to "\"k-2\"", keepDeletion.state to keepDeletion.baseEtag)
        val takeChanged = checkNotNull(resolve(TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, Resolution.TAKE_SERVER))
        assertEquals(TaskState.SYNCED to "Hafermilch", takeChanged.state to summaryOf(takeChanged))

        val serverGoneKeep = checkNotNull(resolve(TaskConflict.BOTH_CHANGED, Resolution.KEEP_MINE, serverGone = true))
        assertEquals(TaskState.CREATED, serverGoneKeep.state)
        assertNull(resolve(TaskConflict.BOTH_CHANGED, Resolution.TAKE_SERVER, serverGone = true))
        assertNull(resolve(TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, Resolution.KEEP_MINE, serverGone = true))
    }

    @Test
    fun aTaskDeletedOnTheServerThatCameBackResolvesAsBothChanged() = runTest {
        val list = lists.choose(einkauf)
        val back = conflict(list.localId, TaskConflict.DELETED_ON_SERVER)
            .copy(server = ics("k", "Hafermilch"), serverEtag = "\"k-3\"")
        val seen = checkNotNull(store.insert(back))

        assertTrue(repository.resolve(seen, Resolution.KEEP_MINE))

        val kept = store.tasks(list.localId).single()
        assertEquals(TaskState.CHANGED to "\"k-3\"", kept.state to kept.baseEtag)
        assertEquals("Vollmilch", summaryOf(kept))
    }

    @Test
    fun deletedHereChangedThereBringsBackTheServerVersion() = runTest {
        val restored = checkNotNull(resolve(TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, Resolution.TAKE_SERVER))

        assertEquals("Hafermilch", summaryOf(restored))
        assertEquals(TaskState.SYNCED, restored.state)
    }

    @Test
    fun aConflictSeenBeforeANewerServerVersionIsNotResolved() = runTest {
        val list = lists.choose(einkauf)
        val seen = checkNotNull(store.insert(conflict(list.localId, TaskConflict.BOTH_CHANGED)))
        store.replace(seen, seen.copy(server = ics("k", "Sojamilch"), serverEtag = "\"k-3\""))

        assertFalse(repository.resolve(seen, Resolution.KEEP_MINE))
        assertFalse(repository.resolve(synced(list.localId, "x", "x"), Resolution.KEEP_MINE))
        assertEquals(TaskState.CONFLICT, store.tasks(list.localId).single().state)
    }

    // Items for the shopping list (task 1.1 of shopping-list)

    @Test
    fun itemsCarryTheExtractedFieldsAndMarkersWithoutDeletedOrUnreadableRows() = runTest {
        val list = lists.choose(einkauf)
        everyState(list.localId).forEach { store.insert(it) }
        store.insert(synced(list.localId, "u", "x").copy(base = "kaputt"))
        val plain = checkNotNull(store.insert(synced(list.localId, "p", "Pfeffer")))
        repository.change(plain.localId, TaskEdit.SetCategories(emptyList()))

        val items = repository.items(list.localId).first().associateBy { it.summary }

        assertEquals(setOf("Brot", "Eier", "Milch", "Bergkäse", "Basmati", "Pfeffer"), items.keys)
        val milch = checkNotNull(items["Milch"])
        assertTrue(milch.completed)
        assertEquals(taskClock.millis(), milch.completedAt)
        assertTrue(milch.pending)
        assertEquals(listOf("Kühlregal"), milch.categories)
        assertEquals("Kühlregal", milch.category)
        assertEquals(TaskConflict.BOTH_CHANGED, items["Bergkäse"]?.conflict)
        assertEquals(TaskUploadError.READ_ONLY, items["Basmati"]?.uploadError)
        assertFalse(checkNotNull(items["Brot"]).pending || checkNotNull(items["Brot"]).completed)
        assertNull(items["Brot"]?.completedAt)
        assertEquals(emptyList<String>(), items["Pfeffer"]?.categories)
        assertNull(items["Pfeffer"]?.category)
        assertEquals(TaskState.CREATED, items["Eier"]?.state)
        assertEquals(plain.href, repository.task(plain.localId)?.href)
        assertNull(repository.task(999))
    }

    // Status and logout

    @Test
    fun statusCountsPerListAndShowsTheProblem() = runTest {
        val list = lists.choose(einkauf)
        everyState(list.localId).forEach { store.insert(it) }
        store.recordProblem(SyncProblem.Offline)

        val status = lists.status().first()

        assertEquals(SyncProblem.Offline, status.problem)
        assertNull(status.lastSuccessAt)
        val counts = status.lists.single()
        assertEquals(listOf(4, 4, 1, 1), listOf(counts.open, counts.pending, counts.conflicts, counts.refused))
        assertEquals(5, repository.unsyncedCount())
    }

    @Test
    fun aRefusedDeletionCountsAsRefused() = runTest {
        val list = lists.choose(einkauf)
        store.insert(
            synced(list.localId, "d", "Salz").copy(
                state = TaskState.DELETED,
                uploadError = TaskUploadError.READ_ONLY,
                localChangeAt = 5,
            ),
        )

        val counts = lists.status().first().lists.single()

        assertEquals(listOf(0, 1, 0, 1), listOf(counts.open, counts.pending, counts.conflicts, counts.refused))
    }

    @Test
    fun clearAllRemovesListsTasksAndStatus() = runTest {
        val list = lists.choose(einkauf)
        repository.create(list.localId, "Milch")
        store.recordSuccess(5)

        repository.clearAll()

        assertTrue(lists.lists().first().isEmpty())
        assertEquals(0, repository.unsyncedCount())
        assertEquals(TaskSyncStatus(null, null, emptyList()), lists.status().first())
    }
}
