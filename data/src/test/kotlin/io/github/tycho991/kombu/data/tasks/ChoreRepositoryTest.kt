package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.TaskRelation
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.relations
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.ChoreCatalog
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreLanguage
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.db.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Task 4.3 of household-chores: rooms with progress, ticking off with undo, completion entries, editing, renaming
 * rooms, starting from the catalog and refused edits (design D5, D10 and D13).
 */
@RunWith(RobolectricTestRunner::class)
class ChoreRepositoryTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private var uids = 0
    private val repository = ChoreRepository(database, taskClock, { ZoneOffset.UTC }) { "kombu-${++uids}" }
    private val today = LocalDate.of(2026, 11, 30)
    private val weekly = ChoreInterval(1, IntervalUnit.WEEKS)
    private val alex = DonePerson("alex", "Alex")

    @After
    fun close() {
        database.close()
    }

    private suspend fun list(writable: Boolean = true, purpose: TaskListPurpose = TaskListPurpose.CHORES): Long =
        database.taskListDao().insert(
            taskList("haushalt-${++uids}").copy(writable = writable, purpose = purpose).toEntity(),
        )

    private suspend fun task(localId: Long): LocalTask? = database.taskDao().byLocalId(localId)?.let {
        store.tasks(it.listId).firstOrNull { task -> task.localId == localId }
    }

    private suspend fun todo(localId: Long): VTodo = checkNotNull(VTodo.parse(checkNotNull(task(localId)?.shown)))

    private suspend fun add(
        listId: Long,
        name: String,
        room: String?,
        due: LocalDate,
        interval: ChoreInterval = weekly,
    ) = (repository.add(listId, ChoreValues(name, room, interval, Effort.MEDIUM, due)) as EditResult.Done).localId

    /** A synced chore in [listId], as another device would have uploaded it. */
    private suspend fun syncedChore(listId: Long, uid: String, name: String, due: LocalDate): Long {
        val chore = VTodo.new(uid, name, taskClock).apply {
            categories = listOf("Kitchen")
            interval = weekly.format()
            effort = Effort.LIGHT.format()
            setDueDate(due, ZoneOffset.UTC)
        }
        val task = LocalTask(
            listId = listId,
            href = "$LIST_HREF$uid.ics",
            base = chore.toIcs(),
            baseEtag = "\"$uid-1\"",
            state = TaskState.SYNCED,
        )
        return checkNotNull(store.insert(task)).localId
    }

    private suspend fun rooms(listId: Long) = repository.rooms(listId, today).first()

    // Chores in the task list

    @Test
    fun aChoreFromKombuIsATaskWithItsChoreProperties() = runTest {
        val haushalt = list()
        val id = (
            repository.add(
                haushalt,
                ChoreValues("Wipe the hob", "Kitchen", ChoreInterval(3, IntervalUnit.DAYS), Effort.MEDIUM, null),
            ) as EditResult.Done
            ).localId

        val todo = todo(id)
        val ics = checkNotNull(task(id)?.shown)
        assertEquals("Wipe the hob", todo.summary)
        assertEquals(listOf("Kitchen"), todo.categories)
        assertEquals("P3D", todo.interval)
        assertEquals("2", todo.effort)
        assertEquals(today.plusDays(3), todo.dueDate(ZoneOffset.UTC))
        assertFalse(ics.contains("RRULE"))
        assertEquals(TaskState.CREATED, task(id)?.state)
    }

    @Test
    fun tasksFromOtherAppsAreOneOffAndTasksWithoutARoomComeLast() = runTest {
        val haushalt = list()
        store.insert(synced(haushalt, "lamp", "Change the lamp").copy(base = ics("lamp", "Change the lamp", "Hall")))
        store.insert(synced(haushalt, "loose", "Water the plants").copy(base = ics("loose", "Water the plants", null)))
        add(haushalt, "Sweep the hall", "Hall", today)

        val rooms = rooms(haushalt)

        assertEquals(listOf("Hall", null), rooms.map { it.name })
        assertEquals(listOf("Sweep the hall", "Change the lamp"), rooms[0].chores.map { it.name })
        val lamp = rooms[0].chores[1]
        assertTrue(lamp.oneOff)
        assertNull(lamp.urgency)
        assertEquals(listOf("Water the plants"), rooms[1].chores.map { it.name })
    }

    @Test
    fun aChoreDueTodayIsDue() = runTest {
        val haushalt = list()
        add(haushalt, "Clean the sink", "Kitchen", today)

        val chore = rooms(haushalt).single().chores.single()

        val urgency = checkNotNull(chore.urgency)
        assertEquals(1.0, urgency.value, 1e-9)
        assertEquals(UrgencyLevel.DUE, urgency.level)
    }

    // Rooms with progress

    @Test
    fun roomsAreSortedByNameWithProgressAndDueCount() = runTest {
        val haushalt = list()
        // A weekly chore due in 3.5 days would be halfway; with days, P4D due in two days is 0.5.
        add(haushalt, "Wipe the hob", "Kitchen", today.plusDays(2), ChoreInterval(4, IntervalUnit.DAYS))
        add(haushalt, "Clean the sink", "Kitchen", today, ChoreInterval(4, IntervalUnit.DAYS))
        add(haushalt, "Clean the mirror", "Bath", today.plusDays(3), ChoreInterval(4, IntervalUnit.DAYS))

        val rooms = rooms(haushalt)

        assertEquals(listOf("Bath", "Kitchen"), rooms.map { it.name })
        assertEquals(0.75, rooms[0].progress.progress, 1e-9)
        assertEquals(0, rooms[0].progress.dueCount)
        assertEquals(0.25, rooms[1].progress.progress, 1e-9)
        assertEquals(1, rooms[1].progress.dueCount)
    }

    @Test
    fun aRoomListsTheMostUrgentChoresFirstThenOneOffTasks() = runTest {
        val haushalt = list()
        val days = ChoreInterval(10, IntervalUnit.DAYS)
        store.insert(synced(haushalt, "lamp", "Change the lamp").copy(base = ics("lamp", "Change the lamp", "Kitchen")))
        add(haushalt, "A", "Kitchen", today.plusDays(8), days)
        add(haushalt, "B", "Kitchen", today.minusDays(3), days)
        add(haushalt, "C", "Kitchen", today.plusDays(2), days)

        val chores = rooms(haushalt).single().chores

        assertEquals(listOf("B", "C", "A", "Change the lamp"), chores.map { it.name })
        assertEquals(listOf(1.3, 0.8, 0.2), chores.take(3).map { Math.round(it.urgency!!.value * 10) / 10.0 })
    }

    // Ticking off a chore

    @Test
    fun tickingOffRecordsACompletionAndMovesTheDueDate() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today.minusDays(1))

        val tick = (repository.tick(sink, alex) as TickResult.Done).tick

        val chore = rooms(haushalt).single().chores.single()
        assertEquals(today.plusWeeks(1), chore.due)
        assertEquals(0.0, checkNotNull(chore.urgency).value, 1e-9)
        assertEquals(TaskState.CHANGED, task(sink)?.state)
        assertTrue(checkNotNull(task(sink)).dueFromTick)
        val entry = checkNotNull(task(tick.completionId))
        assertEquals(TaskState.CREATED, entry.state)
        assertTrue(entry.href.endsWith("/haushalt-1/kombu-2.ics"))
        assertEquals(2, store.pending().size)
    }

    @Test
    fun aCompletionEntryCarriesTheChoreAndThePerson() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)

        val tick = (repository.tick(sink, alex) as TickResult.Done).tick

        val entry = todo(tick.completionId)
        assertEquals("Clean the sink", entry.summary)
        assertEquals(taskClock.instant(), entry.completed)
        assertEquals(listOf(TaskRelation("sink", RelationType.SIBLING)), entry.relations)
        assertTrue(entry.isCompletionEntry)
        assertEquals(alex, entry.donePerson)
        assertEquals("1", entry.effort)
        assertNull(entry.interval)
        val completion = repository.completions(haushalt).first().single()
        assertEquals("alex", completion.login)
        assertEquals("Alex", completion.displayName)
        assertEquals(Effort.LIGHT, completion.effort)
        assertEquals(listOf("Clean the sink"), rooms(haushalt).single().chores.map { it.name })
    }

    @Test
    fun undoLeavesNothingToUpload() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today.minusDays(1))
        val before = rooms(haushalt)

        val tick = (repository.tick(sink, alex) as TickResult.Done).tick
        assertTrue(repository.undo(tick))

        assertEquals(before, rooms(haushalt))
        assertNull(task(tick.completionId))
        assertEquals(emptyList<LocalTask>(), store.pending())
        assertEquals(emptyList<Any>(), repository.completions(haushalt).first())
    }

    @Test
    fun undoAfterAChangeInBetweenRestoresTheEarlierDueDateAsAChange() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today.minusDays(1))
        val tick = (repository.tick(sink, alex) as TickResult.Done).tick
        repository.change(sink, ChoreValues("Scrub the sink", "Kitchen", weekly, Effort.LIGHT, null))
        // The completion was uploaded meanwhile.
        val uploaded = checkNotNull(task(tick.completionId))
        database.taskDao().update(
            uploaded.copy(base = uploaded.local, local = null, state = TaskState.SYNCED).toEntity(),
        )

        assertTrue(repository.undo(tick))

        val chore = checkNotNull(task(sink))
        assertEquals(TaskState.CHANGED, chore.state)
        assertFalse(chore.dueFromTick)
        assertEquals(today.minusDays(1), todo(sink).dueDate(ZoneOffset.UTC))
        assertEquals("Scrub the sink", todo(sink).summary)
        assertEquals(TaskState.DELETED, database.taskDao().byLocalId(tick.completionId)?.state)
        assertEquals(emptyList<Any>(), repository.completions(haushalt).first())
    }

    @Test
    fun undoOfAChoreGoneInBetweenStillRemovesTheCompletion() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)
        val tick = (repository.tick(sink, alex) as TickResult.Done).tick
        database.taskDao().delete(sink)

        assertFalse(repository.undo(tick))

        assertNull(task(tick.completionId))
    }

    @Test
    fun tickingOffAOneOffTaskCompletesItAndRecordsACompletion() = runTest {
        val haushalt = list()
        val lamp = checkNotNull(
            store.insert(
                synced(haushalt, "lamp", "Change the lamp").copy(base = ics("lamp", "Change the lamp", "Hall")),
            ),
        ).localId

        val tick = (repository.tick(lamp, alex) as TickResult.Done).tick

        assertEquals(taskClock.instant(), todo(lamp).completed)
        assertFalse(checkNotNull(task(lamp)).dueFromTick)
        assertEquals(emptyList<ChoreRoom>(), rooms(haushalt))
        assertEquals(listOf("alex"), repository.completions(haushalt).first().map { it.login })
        assertEquals(TaskRelation("lamp", RelationType.SIBLING), todo(tick.completionId).relations.single())

        assertTrue(repository.undo(tick))
        assertNull(todo(lamp).completed)
        assertEquals(listOf("Change the lamp"), rooms(haushalt).single().chores.map { it.name })
    }

    @Test
    fun aChoreTickedOffOfflineIsStoredForTheNextSync() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)

        repository.tick(sink, null)

        val pending = store.pending()
        assertEquals(setOf(TaskState.CHANGED, TaskState.CREATED), pending.map { it.state }.toSet())
        val entry = VTodo.parse(checkNotNull(pending.first { it.state == TaskState.CREATED }.shown))
        assertNull(entry?.donePerson)
    }

    @Test
    fun theStatusCountsATickOnceByItsChore() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)

        repository.tick(sink, null)

        val counts = database.taskViewDao().counts().first().single { it.listId == haushalt }
        assertEquals(1 to 1, counts.open to counts.pending)
    }

    // Editing and deleting a chore

    @Test
    fun aLongerIntervalMovesTheDueDateFromTheDayLastDone() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today.minusDays(1))
        repository.tick(sink, alex)

        val result = repository.change(
            sink,
            ChoreValues("Clean the sink", "Kitchen", ChoreInterval(2, IntervalUnit.WEEKS), Effort.MEDIUM, null),
        )

        assertEquals(EditResult.Done(sink), result)
        assertEquals(today.plusWeeks(2), todo(sink).dueDate(ZoneOffset.UTC))
        assertEquals("P2W", todo(sink).interval)
        assertEquals("2", todo(sink).effort)
        assertFalse(checkNotNull(task(sink)).dueFromTick)
    }

    @Test
    fun renamingAMonthlyChoreKeepsItsDueDateAtTheEndOfAMonth() = runTest {
        val haushalt = list()
        val monthly = ChoreInterval(1, IntervalUnit.MONTHS)
        val oven = add(haushalt, "Clean the oven", "Kitchen", LocalDate.of(2026, 12, 31), monthly)

        repository.change(oven, ChoreValues("Clean the oven well", "Kitchen", monthly, Effort.MEDIUM, null))

        assertEquals(LocalDate.of(2026, 12, 31), todo(oven).dueDate(ZoneOffset.UTC))
        assertEquals("Clean the oven well", todo(oven).summary)
    }

    @Test
    fun aChangeWithoutAMovedDueDateKeepsTheTickMarker() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)
        repository.tick(sink, alex)

        repository.change(sink, ChoreValues("Clean the sink", "Bath", weekly, Effort.LIGHT, null))

        assertTrue(checkNotNull(task(sink)).dueFromTick)
        assertEquals(listOf("Bath"), todo(sink).categories)
    }

    @Test
    fun anExplicitDueDateIsTakenAndAOneOffTaskBecomesAChore() = runTest {
        val haushalt = list()
        val lamp = checkNotNull(
            store.insert(
                synced(haushalt, "lamp", "Change the lamp").copy(base = ics("lamp", "Change the lamp", "Hall")),
            ),
        ).localId
        val plants = checkNotNull(store.insert(synced(haushalt, "plants", "Water the plants"))).localId

        repository.change(lamp, ChoreValues("Change the lamp", "Hall", weekly, Effort.HEAVY, today.plusDays(2)))
        repository.change(plants, ChoreValues("Water the plants", "Hall", weekly, Effort.LIGHT, null))

        assertEquals(today.plusDays(2), todo(lamp).dueDate(ZoneOffset.UTC))
        assertEquals("P1W", todo(lamp).interval)
        assertEquals(today.plusWeeks(1), todo(plants).dueDate(ZoneOffset.UTC))
        assertEquals(listOf("Hall"), todo(plants).categories)
    }

    @Test
    fun deletingAChoreKeepsItsCompletions() = runTest {
        val haushalt = list()
        val sink = syncedChore(haushalt, "sink", "Clean the sink", today)
        repository.tick(sink, alex)
        repository.tick(sink, DonePerson("sam", null))

        assertEquals(EditResult.Done(sink), repository.delete(sink))

        assertEquals(emptyList<ChoreRoom>(), rooms(haushalt))
        assertEquals(listOf("alex", "sam"), repository.completions(haushalt).first().map { it.login })
    }

    // Renaming a room

    @Test
    fun renamingARoomChangesEachOfItsTasks() = runTest {
        val haushalt = list()
        add(haushalt, "Clean the mirror", "Bath", today)
        val synced = syncedChore(haushalt, "tub", "Scrub the tub", today).also {
            repository.change(it, ChoreValues("Scrub the tub", "Bath", weekly, Effort.LIGHT, null))
        }
        store.insert(synced(haushalt, "towels", "Hang towels").copy(base = ics("towels", "Hang towels", "Bath")))
        add(haushalt, "Wipe the hob", "Kitchen", today)
        val tick = (repository.tick(synced, alex) as TickResult.Done).tick

        assertEquals(3, repository.renameRoom(haushalt, "Bath", "Bathroom"))

        assertEquals(listOf("Bathroom", "Kitchen"), rooms(haushalt).map { it.name })
        assertEquals(3, rooms(haushalt).first().chores.size)
        assertEquals(emptyList<String>(), todo(tick.completionId).categories)
        assertEquals(5, store.pending().size)
    }

    @Test
    fun renamingTheRoomWithoutANameGivesItOne() = runTest {
        val haushalt = list()
        store.insert(synced(haushalt, "loose", "Water the plants").copy(base = ics("loose", "Water the plants", null)))

        assertEquals(1, repository.renameRoom(haushalt, null, "Balcony"))

        assertEquals(listOf("Balcony"), rooms(haushalt).map { it.name })
    }

    // Starting from the catalog

    @Test
    fun startingFromTheCatalogAddsTheChoresOfTheChosenRooms() = runTest {
        val haushalt = list()
        val catalog = ChoreCatalog.load(ChoreLanguage.ENGLISH)
        val chosen = catalog.rooms.filter { it.name == "Kitchen" || it.name == "Bathroom" }

        assertEquals(EditResult.Done(0), repository.startFromCatalog(haushalt, chosen))

        val rooms = rooms(haushalt)
        assertEquals(listOf("Bathroom", "Kitchen"), rooms.map { it.name })
        assertEquals(chosen.sumOf { it.chores.size }, rooms.sumOf { it.chores.size })
        val weeklyChore = rooms.flatMap { it.chores }.first { it.schedule == ChoreSchedule.Every(weekly) }
        assertEquals(today.plusDays(4), weeklyChore.due)
        assertTrue(store.pending().all { it.state == TaskState.CREATED })
    }

    // Refused chore edits

    @Test
    fun editsAreRefusedInConflictReadOnlyGoneListsAndForMissingChores() = runTest {
        val haushalt = list()
        val readOnly = list(writable = false)
        val gone = list()
        val shared = syncedChore(readOnly, "shared", "Clean the sink", today)
        val away = syncedChore(gone, "away", "Wipe the hob", today)
        database.taskListDao().byLocalId(gone)?.let {
            database.taskListDao().update(it.copy(state = TaskListState.GONE))
        }
        val conflict = syncedChore(haushalt, "conflict", "Dust the shelf", today).also {
            val row = checkNotNull(task(it))
            val inConflict = row.copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED)
            database.taskDao().update(inConflict.toEntity())
        }
        val deleted = syncedChore(haushalt, "deleted", "Mop the floor", today).also {
            database.taskDao().update(checkNotNull(task(it)).copy(state = TaskState.DELETED).toEntity())
        }
        val values = ChoreValues("Anything", "Kitchen", weekly, Effort.LIGHT, null)
        val before = store.lists().flatMap { store.tasks(it.localId) }

        assertEquals(TickResult.Refused(EditResult.ReadOnly), repository.tick(shared, alex))
        assertEquals(TickResult.Refused(EditResult.ListGone), repository.tick(away, alex))
        assertEquals(TickResult.Refused(EditResult.InConflict), repository.tick(conflict, alex))
        assertEquals(TickResult.Refused(EditResult.NotFound), repository.tick(deleted, alex))
        assertEquals(TickResult.Refused(EditResult.NotFound), repository.tick(999, alex))
        assertEquals(EditResult.ReadOnly, repository.change(shared, values))
        assertEquals(EditResult.InConflict, repository.change(conflict, values))
        assertEquals(EditResult.NotFound, repository.change(deleted, values))
        assertEquals(EditResult.NotFound, repository.change(999, values))
        assertEquals(EditResult.ReadOnly, repository.add(readOnly, values))
        assertEquals(EditResult.ListGone, repository.add(gone, values))
        assertEquals(EditResult.NotFound, repository.add(999, values))
        assertEquals(EditResult.ReadOnly, repository.startFromCatalog(readOnly, emptyList()))
        assertEquals(EditResult.NotFound, repository.startFromCatalog(999, emptyList()))
        assertEquals(0, repository.renameRoom(readOnly, "Kitchen", "Galley"))
        assertEquals(0, repository.renameRoom(999, "Kitchen", "Galley"))
        assertEquals(0, repository.renameRoom(haushalt, "Kitchen", "Galley"))

        assertEquals(before, store.lists().flatMap { store.tasks(it.localId) })
    }

    private fun ics(uid: String, summary: String, room: String?): String =
        VTodo.new(uid, summary, taskClock).apply { categories = listOfNotNull(room) }.toIcs()
}
