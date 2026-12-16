package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.StoreAisle
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addToAisle
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeAisles
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Tasks 2.1 and 5.6 of store-order: learning on the newest link of a store, reading the order from all its links, and
 * renaming a category with its learned place.
 */
@RunWith(RobolectricTestRunner::class)
class StoreOrderTest {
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

    @After
    fun close() {
        database.close()
    }

    private val markt = StoreMark("way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405)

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

    private fun linkIcs(uid: String, linkedAt: String, vararg aisles: Pair<String, Int>): String {
        val clock = Clock.fixed(Instant.parse(linkedAt), ZoneOffset.UTC)
        return VTodo.new(uid, markt.name, clock).apply {
            recordStore(markt.id, markt.location, GeoPosition(markt.latitude, markt.longitude))
            isStoreLink = true
            storeRadius = 60
            complete()
            aisles.forEach { (category, place) -> addToAisle(category, place) }
        }.toIcs()
    }

    private suspend fun syncedLink(
        listId: Long,
        uid: String,
        linkedAt: String = "2026-11-01T10:00:00Z",
        vararg aisles: Pair<String, Int>,
    ): LocalTask = checkNotNull(
        store.insert(
            LocalTask(
                listId = listId,
                href = "$LIST_HREF$uid.ics",
                base = linkIcs(uid, linkedAt, *aisles),
                baseEtag = "\"$uid-1\"",
                state = TaskState.SYNCED,
            ),
        ),
    )

    private suspend fun aisles(localId: Long): List<StoreAisle> =
        checkNotNull(tasks.task(localId)?.shown?.let { VTodo.parse(it, taskClock) }).storeAisles

    @Test
    fun learningOfflineMakesTheLinkAPendingChange() = runTest {
        val listId = list()
        val link = syncedLink(listId, "a")

        val result = links.learn(listId, "way/456", "Kühlregal", 0)

        assertEquals(EditResult.Done(link.localId), result)
        assertEquals(TaskState.CHANGED, tasks.task(link.localId)?.state)
        assertEquals(listOf(StoreAisle("Kühlregal", 1, 0)), aisles(link.localId))
        assertEquals(1L, store.localChangeSeq())
        assertEquals(StoreOrder(mapOf("Kühlregal" to 0.0)), links.order(listId, "way/456").first())
    }

    @Test
    fun learningWithTwoLinksChangesOnlyTheNewest() = runTest {
        val listId = list()
        val older = syncedLink(listId, "a", "2026-11-01T10:00:00Z")
        val newer = syncedLink(listId, "b", "2026-11-02T10:00:00Z")
        val newest = syncedLink(listId, "c", "2026-11-02T10:00:00Z")

        links.learn(listId, "way/456", "Tiefkühl", 2)

        assertEquals(TaskState.SYNCED, tasks.task(older.localId)?.state)
        assertEquals(TaskState.SYNCED, tasks.task(newer.localId)?.state)
        assertEquals(listOf(StoreAisle("Tiefkühl", 1, 2)), aisles(newest.localId))
    }

    @Test
    fun learningSkipsALinkTheOrderIsNotReadFrom() = runTest {
        val listId = list()
        val older = syncedLink(listId, "a", "2026-11-01T10:00:00Z")
        val newest = syncedLink(listId, "b", "2026-11-02T10:00:00Z")
        val noPosition = checkNotNull(VTodo.parse(checkNotNull(newest.base), taskClock)).apply { geo = null }.toIcs()
        store.replace(newest, newest.copy(base = noPosition))

        links.learn(listId, "way/456", "Tiefkühl", 2)

        assertEquals(TaskState.SYNCED, tasks.task(newest.localId)?.state)
        assertEquals(listOf(StoreAisle("Tiefkühl", 1, 2)), aisles(older.localId))
        assertEquals(StoreOrder(mapOf("Tiefkühl" to 2.0)), links.order(listId, "way/456").first())
    }

    @Test
    fun learningSkipsALinkInConflict() = runTest {
        val listId = list()
        val older = syncedLink(listId, "a", "2026-11-01T10:00:00Z")
        val newest = syncedLink(listId, "b", "2026-11-02T10:00:00Z")
        store.replace(newest, newest.copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED))

        assertEquals(EditResult.Done(older.localId), links.learn(listId, "way/456", "Tiefkühl", 2))

        assertEquals(listOf(StoreAisle("Tiefkühl", 1, 2)), aisles(older.localId))
    }

    @Test
    fun aReadOnlyGoneOrUnlinkedListIsRefused() = runTest {
        val shared = list("geteilt", writable = false)
        val link = syncedLink(shared, "a")
        val other = list("anders")

        assertEquals(EditResult.ReadOnly, links.learn(shared, "way/456", "Kühlregal", 0))
        assertEquals(EditResult.NotFound, links.learn(999, "way/456", "Kühlregal", 0))
        assertEquals(EditResult.NotFound, links.learn(other, "way/456", "Kühlregal", 0))

        assertEquals(TaskState.SYNCED, tasks.task(link.localId)?.state)
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun theOrderAddsUpTwoLinksIgnoringCase() = runTest {
        val listId = list()
        syncedLink(listId, "a", "2026-11-01T10:00:00Z", "kühlregal" to 2, "Bäcker" to 0)
        syncedLink(listId, "b", "2026-11-02T10:00:00Z", "Kühlregal" to 3, "Kühlregal" to 4)

        val order = checkNotNull(links.order(listId, "way/456").first())

        assertEquals(mapOf("Kühlregal" to 3.0, "Bäcker" to 0.0), order.places)
    }

    @Test
    fun withoutLearnedLinesOrLinksThereIsNoOrder() = runTest {
        val listId = list()
        syncedLink(listId, "a")

        assertNull(links.order(listId, "way/456").first())
        assertNull(links.order(listId, "node/123").first())
        assertNull(links.order(list("anders"), "way/456").first())
    }

    @Test
    fun aSyncedVersionOfAnotherMemberReachesTheOrder() = runTest {
        val listId = list()
        val link = syncedLink(listId, "a")
        assertNull(links.order(listId, "way/456").first())

        val fromServer = link.copy(
            base = linkIcs("a", "2026-11-01T10:00:00Z", "Obst & Gemüse" to 0, "Tiefkühl" to 1),
            baseEtag = "\"a-2\"",
        )
        store.replace(link, fromServer)

        assertEquals(
            StoreOrder(mapOf("Obst & Gemüse" to 0.0, "Tiefkühl" to 1.0)),
            links.order(listId, "way/456").first(),
        )
    }

    @Test
    fun renamingACategoryMovesItsLearnedPlaceOnTheLinksOfTheList() = runTest {
        val listId = list()
        val older = syncedLink(listId, "a", "2026-11-01T10:00:00Z", "Kühlregal" to 2, "Bäcker" to 0)
        val newer = syncedLink(listId, "b", "2026-11-02T10:00:00Z", "Bäcker" to 1)
        val conflicted = syncedLink(listId, "c", "2026-11-03T10:00:00Z", "kühlregal" to 4)
        store.replace(conflicted, conflicted.copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED))
        val elsewhere = syncedLink(list("anders"), "d", "2026-11-01T10:00:00Z", "Kühlregal" to 1)

        val result = tasks.renameCategory(listId, "kühlregal", "Molkerei")

        assertEquals(CategoryEditResult.Done(changed = 0, leftOut = 0), result)
        assertEquals(TaskState.CHANGED, tasks.task(older.localId)?.state)
        assertEquals(setOf(StoreAisle("Bäcker", 1, 0), StoreAisle("Molkerei", 1, 2)), aisles(older.localId).toSet())
        assertEquals(TaskState.SYNCED, tasks.task(newer.localId)?.state)
        assertEquals(TaskState.CONFLICT, tasks.task(conflicted.localId)?.state)
        assertEquals(listOf(StoreAisle("Kühlregal", 1, 1)), aisles(elsewhere.localId))
        assertEquals(1L, store.localChangeSeq())

        tasks.renameCategory(listId, "Bäcker", null)

        assertEquals(listOf(StoreAisle("Molkerei", 1, 2)), aisles(older.localId))
        assertEquals(emptyList<StoreAisle>(), aisles(newer.localId))
        assertEquals(TaskState.CHANGED, tasks.task(newer.localId)?.state)
    }
}
