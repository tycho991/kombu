package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 3.3 of shared-list-names: every sync refreshes the name and shared state of the chosen lists, and a failed
 * discovery keeps the stored ones (spec sharing, "Marking shared lists and calendars").
 */
class SharedListPullTest : TaskSyncTestBase() {
    @Test
    fun aListSharedByAnotherAccountLosesTheSuffixAndNamesItsOwner() = runTest {
        val path = server.addCollection("Einkauf", owner = SAM, ownerName = "Sam")
        // Chosen before this change: stored with the suffix Nextcloud appends and counted as owned.
        val list = chosen(store, path, "Einkauf (Sam)")

        sync()

        val refreshed = checkNotNull(store.list(list.localId))
        assertEquals("Einkauf", refreshed.name)
        assertFalse(refreshed.owned)
        assertEquals("Sam", refreshed.ownerName)
        assertFalse(refreshed.sharedByMe)
    }

    @Test
    fun sharingAnOwnListAndEndingItArrive() = runTest {
        val (path, list) = shared()
        server.stored.getValue(path).shares += FakeCalDavServer.Share("principals/users/sam")

        sync()
        assertTrue(checkNotNull(store.list(list.localId)).sharedByMe)

        server.stored.getValue(path).shares.clear()
        sync()
        assertFalse(checkNotNull(store.list(list.localId)).sharedByMe)
    }

    @Test
    fun aFailedDiscoveryKeepsTheStoredState() = runTest {
        val (path, list) = shared()
        server.stored.getValue(path).shares += FakeCalDavServer.Share("principals/groups/family")
        sync()
        server.stored.getValue(path).name = "Wocheneinkauf"
        server.stored.getValue(path).shares.clear()
        server.fail(500) { it.method == "PROPFIND" && it.url.encodedPath == FakeCalDavServer.HOME }

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.ServerError(500)), result)
        val kept = checkNotNull(store.list(list.localId))
        assertEquals("Einkauf", kept.name)
        assertTrue(kept.owned)
        assertTrue(kept.sharedByMe)
    }

    private companion object {
        const val SAM = "/remote.php/dav/principals/users/sam/"
    }
}
