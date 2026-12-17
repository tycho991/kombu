package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 3.3 of shared-list-names: every sync refreshes the name and shared state of the plan calendar, and a failed
 * discovery keeps the stored ones (spec sharing, "Marking shared lists and calendars").
 */
class SharedPlanPullTest : MealSyncTestBase() {
    @Test
    fun aCalendarSharedByAnotherAccountLosesTheSuffixAndNamesItsOwner() = runTest {
        val path = server.addCollection("Essensplan", components = setOf("VEVENT"), owner = SAM, ownerName = "Sam")
        // Chosen before this change: stored with the suffix Nextcloud appends.
        store.choose(
            PlanCalendar(
                href = web.url(path).toString(),
                name = "Essensplan (Sam)",
                color = null,
                description = null,
                writable = true,
                owned = false,
            ),
        )

        sync()

        val refreshed = checkNotNull(store.current)
        assertEquals("Essensplan", refreshed.name)
        assertFalse(refreshed.owned)
        assertEquals("Sam", refreshed.ownerName)
        assertFalse(refreshed.sharedByMe)
    }

    @Test
    fun sharingTheOwnPlanAndEndingItArrive() = runTest {
        val (path, _) = plan()
        server.stored.getValue(path).shares += FakeCalDavServer.Share("principals/users/sam")

        sync()
        assertTrue(checkNotNull(store.current).sharedByMe)

        server.stored.getValue(path).shares.clear()
        sync()
        assertFalse(checkNotNull(store.current).sharedByMe)
    }

    @Test
    fun aFailedDiscoveryKeepsTheStoredState() = runTest {
        val (path, _) = plan()
        server.stored.getValue(path).shares += FakeCalDavServer.Share("principals/groups/family")
        sync()
        server.stored.getValue(path).name = "Wochenplan"
        server.stored.getValue(path).shares.clear()
        server.fail(500) { it.method == "PROPFIND" && it.url.encodedPath == FakeCalDavServer.HOME }

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.ServerError(500)), result)
        val kept = checkNotNull(store.current)
        assertEquals("Essensplan", kept.name)
        assertTrue(kept.owned)
        assertTrue(kept.sharedByMe)
    }

    private companion object {
        const val SAM = "/remote.php/dav/principals/users/sam/"
    }
}
