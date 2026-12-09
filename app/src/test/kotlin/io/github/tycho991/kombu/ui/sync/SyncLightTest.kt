package io.github.tycho991.kombu.ui.sync

import io.github.tycho991.kombu.data.recipes.SyncProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 4.1 of shopping-list-layout: the state of the status light (design D7, spec sync-indicator). */
class SyncLightTest {
    private fun state(problem: SyncProblem? = null, pending: Int = 0, attention: Int = 0, running: Boolean = false) =
        syncLight(running, problem, pending, attention).state

    @Test
    fun allSyncedIsGreen() {
        assertEquals(SyncLightState.GREEN, state())
    }

    @Test
    fun changesWaitingAreYellow() {
        assertEquals(SyncLightState.YELLOW, state(pending = 2))
    }

    @Test
    fun offlineIsYellowAlsoWithNothingPending() {
        assertEquals(SyncLightState.YELLOW, state(problem = SyncProblem.Offline))
        assertEquals(SyncLightState.YELLOW, state(problem = SyncProblem.Offline, pending = 3))
    }

    @Test
    fun aConflictWhileOfflineIsRed() {
        assertEquals(SyncLightState.RED, state(problem = SyncProblem.Offline, attention = 1))
        assertEquals(SyncLightState.RED, state(pending = 2, attention = 1))
    }

    @Test
    fun rejectedCredentialsAndEveryOtherProblemAreRed() {
        listOf(
            SyncProblem.CredentialsRejected,
            SyncProblem.ServerError(500),
            SyncProblem.CookbookMissing,
            SyncProblem.CookbookTooOld("0.9.0"),
        ).forEach { problem -> assertEquals(problem.toString(), SyncLightState.RED, state(problem = problem)) }
    }

    @Test
    fun beforeTheFirstSyncTheLightIsGreen() {
        // Nothing is uploaded yet and no sync failed; the sheet says "Not synced yet".
        assertEquals(SyncLightState.GREEN, state(problem = null, pending = 0))
    }

    @Test
    fun aRunningSyncKeepsTheState() {
        val light = syncLight(running = true, problem = null, pending = 2, attention = 0)

        assertEquals(SyncLightState.YELLOW, light.state)
        assertTrue(light.running)
        assertEquals(SyncLightState.RED, state(problem = SyncProblem.CredentialsRejected, running = true))
    }
}
