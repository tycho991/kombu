package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 4.4 of shopping-list-layout: the status light in the shopping list's title bar, its sheet, and pulling the
 * list down (spec shopping-list, "Sync status of the shopping list", and spec sync-indicator).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class ShoppingSyncLightTest : ShoppingTestBase() {
    private val light = hasContentDescription("Sync:", substring = true)

    /** What the light tells a screen reader. */
    private fun description(): String? = composeRule.onAllNodes(light).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun waitForLight(summary: String) =
        waitUntilRead("the light saying $summary", ::description) { it == "Sync: $summary. Show details." }

    private fun tick(name: String) {
        composeRule.onNode(isToggleable() and hasParent(hasText(name))).performClick()
        composeRule.waitForIdle()
    }

    /** Pulls the list down from the row of [name], further than the refresh threshold. */
    private fun pullFrom(name: String) {
        composeRule.onNodeWithText(name).performTouchInput { swipeDown(startY = centerY, endY = centerY + PULL) }
        composeRule.waitForIdle()
    }

    private fun waitForSyncNow() = waitUntilRead("a sync asked for", { app.sync.calls.toList() }) { "syncNow" in it }

    @Test
    fun offlineInTheSupermarketTheLightIsYellowAndTheSheetSaysWhy() {
        start {
            val list = chosen("einkauf", "Einkauf")
            listOf("Milch", "Brot", "Eier").forEach { item(list, it) }
        }
        waitFor("Eier")
        listOf("Milch", "Brot", "Eier").forEach(::tick)
        waitFor("Done (3)")
        runBlocking { app.taskStore.recordProblem(SyncProblem.Offline) }

        waitForLight("Offline · 3 changes waiting")
        composeRule.onNode(light).performClick()

        waitFor("The last sync failed: the server cannot be reached", substring = true)
        waitFor("3 changes are not uploaded yet.")
        waitFor("Not synced yet.")
        composeRule.onNodeWithText("Sync now").performClick()
        waitForSyncNow()
    }

    @Test
    fun backOnlineWithNothingPendingTheLightIsGreen() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
            runBlocking { taskStore.recordProblem(SyncProblem.Offline) }
        }
        waitForLight("Offline")

        runBlocking { app.taskStore.recordSuccess(app.now) }

        waitForLight("All synced")
    }

    @Test
    fun theFieldFollowsTheTitleWithNoStatusLine() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }
        waitFor("Milch")
        waitForLight("All synced")

        assertEquals(0, count(hasText("synced", substring = true, ignoreCase = true)))
        assertEquals(0, count(hasText("Sync now")))
    }

    @Test
    fun rejectedCredentialsTurnTheLightRedAndTheSheetOffersTheSignIn() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
            runBlocking { taskStore.recordProblem(SyncProblem.CredentialsRejected) }
        }
        waitForLight("Sign in again to keep syncing")

        composeRule.onNode(light).performClick()

        waitFor("Your Nextcloud no longer accepts", substring = true)
        waitFor("Sign in again")
        assertEquals(0, count(hasText("Sync now")))
    }

    @Test
    fun aDeletionTheServerRefusedTurnsTheLightRed() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
            item(list, "Salz") { copy(state = TaskState.DELETED, uploadError = TaskUploadError.READ_ONLY) }
            runBlocking { taskStore.recordSuccess(now) }
        }
        waitFor("Milch")

        waitForLight("1 needs attention")
    }

    @Test
    fun aConflictTurnsTheLightRedAndTheSheetCountsIt() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch") {
                copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED, server = base)
            }
            runBlocking { taskStore.recordSuccess(now) }
        }
        waitForLight("1 needs attention")

        composeRule.onNode(light).performClick()

        waitFor("1 conflict")
        waitFor("Last synced:", substring = true)
    }

    @Test
    fun aRunningSyncShowsInTheLightUntilItEnds() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }
        waitForLight("All synced")

        app.sync.running.value = true
        waitForLight("Syncing…")
        app.sync.running.value = false

        waitForLight("All synced")
    }

    @Test
    fun pullingTheListDownSyncsAlsoWithoutNetwork() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
            item(list, "Brot")
            runBlocking { taskStore.recordProblem(SyncProblem.Offline) }
        }
        waitFor("Milch")

        pullFrom("Brot")

        waitForSyncNow()
        // Without network the list stays as it is and the light stays yellow (spec "Pulling without network").
        waitForLight("Offline")
        assertTrue(count(hasText("Milch")) > 0)
    }

    @Test
    fun aReadOnlyListCanBePulled() {
        start {
            val list = chosen("geteilt", "Geteilt", writable = false)
            item(list, "Spülmittel")
        }
        waitFor("Spülmittel")

        pullFrom("Spülmittel")

        waitForSyncNow()
    }

    @Test
    fun anEmptyListCanBePulled() {
        lateinit var list: LocalTaskList
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Nothing on the list", substring = true)

        // Well below the text, where nothing is drawn: the whole screen below the field can be pulled.
        composeRule.onNodeWithText("Nothing on the list", substring = true).performTouchInput {
            swipeDown(startY = bottom + BELOW, endY = bottom + BELOW + PULL)
        }
        composeRule.waitForIdle()

        waitForSyncNow()
        assertTrue(items(list).isEmpty())
    }

    private companion object {
        /** Further than the pull's threshold, in pixels. */
        const val PULL = 900f

        /** Distance below the empty list's text, in pixels. */
        const val BELOW = 600f
    }
}
