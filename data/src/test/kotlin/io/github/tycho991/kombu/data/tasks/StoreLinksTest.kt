package io.github.tycho991.kombu.data.tasks

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_9_10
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Tasks 3.1 to 3.3 of store-detection: store links as hidden helper tasks, linking and unlinking, the store on ticked
 * items, and the migration to version 10.
 */
@RunWith(RobolectricTestRunner::class)
class StoreLinksTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private var uids = 0
    private val tasks = TaskRepository(database, taskClock) { "kombu-${++uids}" }
    private val links = StoreLinkRepository(database, tasks, taskClock) { "link-${++uids}" }
    private val lists = TaskListRepository(
        database,
        object : TaskListsApi {
            override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
                NextcloudResult.Failure(NextcloudError.Unreachable)

            override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
                NextcloudResult.Failure(NextcloudError.Unreachable)
        },
    )

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KombuDatabase::class.java)

    @After
    fun close() {
        database.close()
    }

    private val markt = StoreMark("way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405)
    private val laden = StoreMark("node/123", "Laden an der Ecke", null, 52.53, 13.41)

    private suspend fun list(path: String = "einkauf", writable: Boolean = true): Long = lists.choose(
        TaskList(
            "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
            path,
            null,
            "ctag",
            null,
            writable,
        ),
    ).localId

    private fun linkIcs(uid: String, mark: StoreMark = markt, radius: Int = 60): String =
        VTodo.new(uid, mark.name, taskClock).apply {
            recordStore(mark.id, mark.location, GeoPosition(mark.latitude, mark.longitude))
            isStoreLink = true
            storeRadius = radius
            complete()
        }.toIcs()

    private suspend fun syncedLink(listId: Long, uid: String, mark: StoreMark = markt): LocalTask = checkNotNull(
        store.insert(
            LocalTask(
                listId = listId,
                href = "$LIST_HREF$uid.ics",
                base = linkIcs(uid, mark),
                baseEtag = "\"$uid-1\"",
                state = TaskState.SYNCED,
            ),
        ),
    )

    private suspend fun shown(localId: Long): VTodo =
        checkNotNull(tasks.task(localId)?.shown?.let { VTodo.parse(it, taskClock) })

    // Store links are not items

    @Test
    fun aDownloadedLinkIsNoItemNoPurchaseAndALinkedStore() = runTest {
        val listId = list()
        syncedLink(listId, "l")
        val milch = synced(listId, "m", "Milch").let { it.copy(base = completed(checkNotNull(it.base))) }
        store.insert(milch)

        assertEquals(listOf("Milch"), tasks.items(listId).first().map { it.summary })
        assertEquals(listOf("Milch"), tasks.items(null).first().map { it.summary })
        assertEquals(listOf("Milch"), tasks.purchases(listId).first().map { it.name })
        assertEquals(
            listOf("Milch"),
            tasks.tasks(listId).first().mapNotNull { it.shown }.map { VTodo.parse(it)?.summary },
        )
        val linked = links.linkedStores().first().single()
        assertEquals(
            LinkedStore(listId, "way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405, 60, taskClock.millis()),
            linked,
        )
    }

    @Test
    fun aCategoryRenameLeavesLinksAlone() = runTest {
        val listId = list()
        val link = syncedLink(listId, "l")

        tasks.renameCategory(listId, "Markt am Platz", "Neu")

        assertEquals(TaskState.SYNCED, tasks.task(link.localId)?.state)
    }

    // Linking a store to a list

    @Test
    fun linkingOfflineCreatesAPendingCompletedTask() = runTest {
        val listId = list()

        val result = links.link(listId, markt, 60)

        val localId = (result as EditResult.Done).localId
        val task = checkNotNull(tasks.task(localId))
        val todo = shown(localId)
        assertEquals(TaskState.CREATED, task.state)
        assertEquals(TaskStatus.COMPLETED, todo.status)
        assertEquals("Markt am Platz", todo.summary)
        assertEquals("way/456", todo.storeId)
        assertTrue(todo.isStoreLink)
        assertEquals(60, todo.storeRadius)
        assertEquals("Markt am Platz, Hauptstraße 1", todo.location)
        assertEquals(GeoPosition(52.52, 13.405), todo.geo)
        assertEquals(1L, store.localChangeSeq())
        assertTrue(tasks.items(listId).first().isEmpty())
        assertTrue(tasks.purchases(listId).first().isEmpty())
        assertEquals(listOf("way/456"), links.linkedStores().first().map { it.id })
    }

    @Test
    fun aStoreWithoutAddressIsLinkedByItsName() = runTest {
        val listId = list()

        links.link(listId, laden, 0)

        val linked = links.linkedStores().first().single()
        assertNull(linked.address)
        assertEquals(1, linked.radiusMeters)
        assertEquals("Laden an der Ecke", linked.name)
    }

    @Test
    fun unlinkingDeletesEveryDuplicateOfTheStoreInTheList() = runTest {
        val listId = list()
        val first = syncedLink(listId, "a")
        val second = syncedLink(listId, "b")
        val other = syncedLink(listId, "c", laden)
        val created = (links.link(listId, markt, 60) as EditResult.Done).localId

        assertEquals(2, links.linkedStores().first().size)
        assertEquals(EditResult.Done(listId), links.unlink(listId, "way/456"))

        assertEquals(TaskState.DELETED, tasks.task(first.localId)?.state)
        assertEquals(TaskState.DELETED, tasks.task(second.localId)?.state)
        assertNull(tasks.task(created))
        assertEquals(TaskState.SYNCED, tasks.task(other.localId)?.state)
        assertEquals(listOf("node/123"), links.linkedStores().first().map { it.id })
    }

    @Test
    fun unlinkingRemovesALinkInConflictToo() = runTest {
        val listId = list()
        val first = syncedLink(listId, "a")
        val second = syncedLink(listId, "b")
        val server = checkNotNull(second.base)
        store.replace(
            second,
            second.copy(
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
                server = server,
                serverEtag = "\"b-2\"",
            ),
        )

        assertEquals(EditResult.Done(listId), links.unlink(listId, "way/456"))

        assertEquals(TaskState.DELETED, tasks.task(first.localId)?.state)
        val removed = checkNotNull(tasks.task(second.localId))
        assertEquals(TaskState.DELETED to null, removed.state to removed.conflict)
        assertNull(removed.server)
        assertEquals("\"b-2\"" to server, removed.baseEtag to removed.base)
        assertTrue(links.linkedStores().first().isEmpty())
    }

    @Test
    fun unlinkingKeepsWhatAnotherAppMadeOfALinkInConflict() = runTest {
        val listId = list()
        val link = syncedLink(listId, "a")
        val item = VTodo.new("a", "Markt-Einkauf", taskClock).toIcs()
        store.replace(
            link,
            link.copy(
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
                server = item,
                serverEtag = "\"a-2\"",
            ),
        )

        assertEquals(EditResult.Done(listId), links.unlink(listId, "way/456"))

        val kept = checkNotNull(tasks.task(link.localId))
        assertEquals(TaskState.SYNCED to null, kept.state to kept.conflict)
        assertEquals("\"a-2\"" to item, kept.baseEtag to kept.base)
        assertTrue(links.linkedStores().first().isEmpty())
    }

    @Test
    fun unlinkingKeepsALinkInConflictThatAnotherAppPointedAtAnotherStore() = runTest {
        val listId = list()
        val link = syncedLink(listId, "a")
        val other = checkNotNull(VTodo.parse(checkNotNull(link.base), taskClock)).apply { storeId = "way/789" }.toIcs()
        store.replace(
            link,
            link.copy(
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
                server = other,
                serverEtag = "\"a-2\"",
                dueFromTick = true,
            ),
        )

        assertEquals(EditResult.Done(listId), links.unlink(listId, "way/456"))

        val kept = checkNotNull(tasks.task(link.localId))
        assertEquals(TaskState.SYNCED to other, kept.state to kept.base)
        assertFalse(kept.dueFromTick)
        assertEquals(listOf("way/789"), links.linkedStores().first().map { it.id })
    }

    @Test
    fun theSameStoreLinkedToTwoListsShowsOncePerList() = runTest {
        val einkauf = list()
        val markt2 = list("markt")
        syncedLink(einkauf, "a")
        syncedLink(einkauf, "b")
        syncedLink(markt2, "c")

        assertEquals(
            setOf(einkauf to "way/456", markt2 to "way/456"),
            links.linkedStores().first().map { it.listId to it.id }.toSet(),
        )
        assertEquals(2, links.linkedStores().first().size)
    }

    @Test
    fun aReadOnlyOrMissingListRefusesBoth() = runTest {
        val shared = list("geteilt", writable = false)
        val link = syncedLink(shared, "a")

        assertEquals(EditResult.ReadOnly, links.link(shared, laden, 40))
        assertEquals(EditResult.ReadOnly, links.unlink(shared, "way/456"))
        assertEquals(EditResult.NotFound, links.link(999, laden, 40))
        assertEquals(EditResult.NotFound, links.unlink(999, "way/456"))

        assertEquals(TaskState.SYNCED, tasks.task(link.localId)?.state)
        assertEquals(1, links.linkedStores().first().size)
        assertEquals(0L, store.localChangeSeq())
    }

    // The store on ticked items

    @Test
    fun tickedInAStoreRecordsTheStore() = runTest {
        val listId = list()
        val milch = checkNotNull(store.insert(synced(listId, "m", "Milch")))

        assertEquals(EditResult.Done(milch.localId), tasks.change(milch.localId, TaskEdit.CompleteIn(markt)))

        val todo = shown(milch.localId)
        assertEquals(TaskStatus.COMPLETED, todo.status)
        assertEquals("way/456", todo.storeId)
        assertFalse(todo.isStoreLink)
        assertEquals("Markt am Platz, Hauptstraße 1", todo.location)
        assertEquals(GeoPosition(52.52, 13.405), todo.geo)
        assertEquals(listOf("Milch"), tasks.items(listId).first().map { it.summary })
        assertTrue(links.linkedStores().first().isEmpty())
    }

    @Test
    fun tickedWithoutAStoreRecordsNone() = runTest {
        val listId = list()
        val milch = checkNotNull(store.insert(synced(listId, "m", "Milch")))

        tasks.change(milch.localId, TaskEdit.Complete)

        val todo = shown(milch.localId)
        assertEquals(TaskStatus.COMPLETED, todo.status)
        assertNull(todo.storeId)
        assertNull(todo.location)
        assertNull(todo.geo)
    }

    @Test
    fun tickedAgainRemovesTheStore() = runTest {
        val listId = list()
        val milch = checkNotNull(store.insert(synced(listId, "m", "Milch")))
        tasks.change(milch.localId, TaskEdit.CompleteIn(markt))

        tasks.change(milch.localId, TaskEdit.Reopen)

        val todo = shown(milch.localId)
        assertEquals(TaskStatus.NEEDS_ACTION, todo.status)
        assertNull(todo.storeId)
        assertNull(todo.location)
        assertNull(todo.geo)
        assertFalse(checkNotNull(tasks.task(milch.localId)?.local).contains("X-KOMBU-STORE"))
    }

    @Test
    fun boughtAgainByNameRemovesTheStore() = runTest {
        val listId = list()
        val milch = checkNotNull(store.insert(synced(listId, "m", "Milch")))
        tasks.change(milch.localId, TaskEdit.CompleteIn(markt))

        tasks.change(milch.localId, TaskEdit.Reuse(null, null))

        val todo = shown(milch.localId)
        assertEquals(TaskStatus.NEEDS_ACTION, todo.status)
        assertNull(todo.storeId)
        assertNull(todo.location)
        assertNull(todo.geo)
    }

    @Test
    fun aLocationOfAnotherAppIsKept() = runTest {
        val listId = list()
        val ics = VTodo.new("b", "Brötchen", taskClock).apply {
            location = "Bäckerei"
            geo = GeoPosition(52.5, 13.4)
        }.toIcs()
        val brot = checkNotNull(store.insert(synced(listId, "b", "Brötchen").copy(base = ics)))

        tasks.change(brot.localId, TaskEdit.Complete)
        tasks.change(brot.localId, TaskEdit.Reopen)
        tasks.change(brot.localId, TaskEdit.Reuse(null, null))

        val todo = shown(brot.localId)
        assertEquals("Bäckerei", todo.location)
        assertEquals(GeoPosition(52.5, 13.4), todo.geo)
    }

    @Test
    fun tickedInAStoreKeepsALocationOfAnotherApp() = runTest {
        val listId = list()
        val ics = VTodo.new("b", "Brötchen", taskClock).apply { location = "Bäckerei" }.toIcs()
        val brot = checkNotNull(store.insert(synced(listId, "b", "Brötchen").copy(base = ics)))

        tasks.change(brot.localId, TaskEdit.CompleteIn(markt))

        val ticked = shown(brot.localId)
        assertEquals(TaskStatus.COMPLETED, ticked.status)
        assertNull(ticked.storeId)
        assertEquals("Bäckerei", ticked.location)
        tasks.change(brot.localId, TaskEdit.Reopen)
        assertEquals("Bäckerei", shown(brot.localId).location)
    }

    // Migration

    @Test
    fun migrationTenFindsLinksAndForgetsTheirPurchases() {
        val name = "migration-10-test.db"
        migrations.createDatabase(name, 9).use { db ->
            db.execSQL(
                "INSERT INTO task_lists (localId, href, name, writable, state, purpose) " +
                    "VALUES (1, 'https://x/calendars/alex/einkauf/', 'x', 1, 'ACTIVE', 'SHOPPING')",
            )
            fun task(localId: Int, summary: String, ics: String) = db.execSQL(
                "INSERT INTO tasks (localId, listId, href, baseIcs, state, summary, categories, completed, " +
                    "completedAt, readable) VALUES (?, 1, ?, ?, 'SYNCED', ?, '', 1, ?, 1)",
                arrayOf<Any?>(localId, "https://x/$localId.ics", ics, summary, taskClock.millis()),
            )
            task(1, "Markt am Platz", linkIcs("l"))
            val bought = VTodo.new("m", "Milch", taskClock).apply {
                complete()
                recordStore("way/456", markt.location, GeoPosition(52.52, 13.405))
            }.toIcs()
            task(2, "Milch", bought)
            task(3, "Brot", completed(ics("b", "Brot")))
            // The helper creates no triggers: the purchases of version 9, the link's among them, are written here.
            listOf("Markt am Platz", "Milch", "Brot").forEach {
                db.execSQL(
                    "INSERT INTO purchase (listId, name, boughtAt) VALUES (1, ?, ?)",
                    arrayOf<Any?>(it, taskClock.millis()),
                )
            }
        }

        val migrated = migrations.runMigrationsAndValidate(name, 10, true, MIGRATION_9_10)
        fun strings(sql: String): List<String> = migrated.query(sql).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        val rows = strings(
            "SELECT localId || '|' || IFNULL(kind, '-') || '|' || IFNULL(storeId, '-') || '|' || " +
                "IFNULL(storeRadius, '-') || '|' || IFNULL(storeName, '-') || '|' || IFNULL(storeLat, '-') " +
                "FROM tasks ORDER BY localId",
        )
        val purchases = strings("SELECT name FROM purchase ORDER BY name")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(
            listOf(
                "1|STORE|way/456|60|Markt am Platz, Hauptstraße 1|52.52",
                "2|ONE_OFF|way/456|-|Markt am Platz, Hauptstraße 1|52.52",
                "3|-|-|-|-|-",
            ),
            rows,
        )
        assertEquals(listOf("Brot", "Milch"), purchases)
    }
}
