package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.StoreAisle
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addToAisle
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeAisles
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Store links are on no screen, so their conflicts are decided without asking (design D2 of store-order): a removed
 * link stays removed against what was learned on it, and a link that does not merge keeps the server's version.
 */
class StoreLinkSyncTest : TaskSyncTestBase() {
    private fun linkIcs(): VTodo = VTodo.new("link", "Markt am Platz", clock).apply {
        recordStore("way/456", "Markt am Platz, Hauptstraße 1", GeoPosition(52.52, 13.405))
        isStoreLink = true
        storeRadius = 60
        complete()
    }

    /** A list with a link of the store `way/456`, synced once. */
    private suspend fun linked(): Pair<String, LocalTask> {
        val (path, _) = shared()
        server.putObject(path, "link.ics", linkIcs().toIcs())
        sync()
        return path to checkNotNull(store.task("Markt am Platz"))
    }

    /** Another member changes the server's link in [path]. */
    private fun elsewhere(path: String, change: VTodo.() -> Unit): String {
        val todo = checkNotNull(onServer(path, "link")).apply(change)
        return server.putObject(path, "link.ics", todo.toIcs())
    }

    @Test
    fun learnedHereAndRemovedElsewhereIsRemoved() = runTest {
        val (path, link) = linked()
        edit(link) { addToAisle("Kühlregal", 0) }
        server.removeObject(path, "link.ics")

        val (_, requests) = sync()

        assertNull(store.byHref(link.href))
        assertTrue(requests.none { it.startsWith("PUT") })
        assertNull(onServer(path, "link"))
    }

    @Test
    fun learnedHereAndGoneDuringThePushIsRemoved() = runTest {
        val (_, link) = linked()
        edit(link) { addToAisle("Kühlregal", 0) }
        server.fail(404) { isPut(it) }

        sync()

        assertNull(store.byHref(link.href))
    }

    @Test
    fun removedHereAndLearnedElsewhereIsRemoved() = runTest {
        val (path, link) = linked()
        store.edit(link, link.copy(state = TaskState.DELETED, localChangeAt = 3))
        elsewhere(path) { addToAisle("Tiefkühl", 1) }

        val (_, requests) = sync()

        assertNull(store.byHref(link.href))
        assertNull(onServer(path, "link"))
        assertEquals(2, requests.count { it.startsWith("DELETE") })
    }

    @Test
    fun aLinkThatDoesNotMergeKeepsTheServersVersion() = runTest {
        val (path, link) = linked()
        edit(link) {
            location = "Markt, Hauptstraße 1"
            addToAisle("Kühlregal", 0)
        }
        val etag = elsewhere(path) { location = "Markt am Platz, Hauptstraße 1a" }

        sync()

        val stored = checkNotNull(store.byHref(link.href))
        assertEquals(TaskState.SYNCED, stored.state)
        assertEquals(etag, stored.baseEtag)
        val shown = checkNotNull(stored.shown?.let { VTodo.parse(it) })
        assertEquals("Markt am Platz, Hauptstraße 1a", shown.location)
        assertEquals(emptyList<StoreAisle>(), shown.storeAisles)
        assertEquals("Markt am Platz, Hauptstraße 1a", onServer(path, "link")?.location)
    }

    @Test
    fun aNewLinkMeetingAnotherVersionTakesTheServersVersion() = runTest {
        val (path, list) = shared()
        val sent = store.add(
            LocalTask(
                listId = list.localId,
                href = href(path, "link"),
                local = linkIcs().apply { addToAisle("Kühlregal", 0) }.toIcs(),
                state = TaskState.CREATED,
                localChangeAt = 2,
            ),
        )
        var etag = ""
        store.duringPush = {
            etag = server.putObject(path, "link.ics", linkIcs().apply { addToAisle("Tiefkühl", 1) }.toIcs())
        }

        sync()

        val stored = checkNotNull(store.byHref(sent.href))
        assertEquals(TaskState.SYNCED to etag, stored.state to stored.baseEtag)
        assertEquals(
            listOf(StoreAisle("Tiefkühl", 1, 1)),
            stored.shown?.let { VTodo.parse(it) }?.storeAisles,
        )
    }

    @Test
    fun aReadOnlyAnswerToTheSecondDeleteKeepsTheRemovalPending() = runTest {
        val (path, link) = linked()
        store.edit(link, link.copy(state = TaskState.DELETED, localChangeAt = 3))
        elsewhere(path) { addToAisle("Tiefkühl", 1) }
        var deletes = 0
        server.fail(403) { it.method == "DELETE" && ++deletes == 2 }

        sync()

        assertEquals(TaskState.DELETED, store.byHref(link.href)?.state)
        assertEquals(false, store.lists().single().writable)
        assertTrue(onServer(path, "link") != null)
    }

    @Test
    fun aLinkAnotherAppTurnedIntoAnItemIsKeptAsThat() = runTest {
        val (path, link) = linked()
        edit(link) { addToAisle("Kühlregal", 0) }
        elsewhere(path) {
            isStoreLink = false
            summary = "Markt-Einkauf"
        }

        sync()

        val stored = checkNotNull(store.byHref(link.href))
        assertEquals(TaskState.SYNCED, stored.state)
        assertEquals("Markt-Einkauf", summaryOf(stored))
        assertEquals(emptyList<StoreAisle>(), stored.shown?.let { VTodo.parse(it) }?.storeAisles)
        assertEquals(emptyList<StoreAisle>(), onServer(path, "link")?.storeAisles)
    }

    @Test
    fun removedHereAndTurnedIntoAnItemElsewhereIsKept() = runTest {
        val (path, link) = linked()
        store.edit(link, link.copy(state = TaskState.DELETED, localChangeAt = 3))
        elsewhere(path) { isStoreLink = false }

        sync()

        assertEquals(TaskState.SYNCED, store.byHref(link.href)?.state)
        assertTrue(onServer(path, "link") != null)
    }

    @Test
    fun removedHereAndPointedAtAnotherStoreElsewhereIsKept() = runTest {
        val (path, link) = linked()
        store.edit(link, link.copy(state = TaskState.DELETED, localChangeAt = 3))
        elsewhere(path) { storeId = "way/789" }

        sync()

        assertEquals(TaskState.SYNCED, store.byHref(link.href)?.state)
        assertEquals("way/789", onServer(path, "link")?.storeId)
    }

    @Test
    fun learnedHereAndPointedAtAnotherStoreElsewhereTakesTheServersVersion() = runTest {
        val (path, link) = linked()
        edit(link) { addToAisle("Kühlregal", 0) }
        elsewhere(path) { storeId = "way/789" }

        sync()

        val stored = checkNotNull(store.byHref(link.href))
        assertEquals(TaskState.SYNCED to null, stored.state to stored.conflict)
        val shown = checkNotNull(stored.shown?.let { VTodo.parse(it) })
        assertEquals("way/789" to emptyList<StoreAisle>(), shown.storeId to shown.storeAisles)
        assertEquals(emptyList<StoreAisle>(), onServer(path, "link")?.storeAisles)
    }
}
