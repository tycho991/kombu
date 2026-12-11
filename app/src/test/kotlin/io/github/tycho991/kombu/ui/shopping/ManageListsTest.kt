package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.tasks.TaskListState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 3.1 of shopping-list: choosing, creating and stopping lists (spec "Managing lists", "Stopping …"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ManageListsTest : ShoppingTestBase() {
    @Test
    fun choosingASharedListShowsItInTheShoppingList() {
        start {
            lists.add("einkauf_shared_by_bob", "Einkauf", owned = false, ownerName = "Bob")
            lists.add("privat", "Privat")
        }

        openManageLists()
        waitFor("Einkauf")
        // Task 4.3 of shared-list-names: the share symbol instead of a text about sharing; an own list has none.
        composeRule.onNodeWithContentDescription("Shared by Bob", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Shared", substring = true, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onAllNodesWithText("Shared by", substring = true).assertCountEquals(0)
        composeRule.onAllNodes(isToggleable())[0].performClick()
        waitUntil("a list chosen") { runBlocking { app.taskLists.lists().first() }.isNotEmpty() }
        goBack()

        waitFor("Nothing on the list", substring = true)
        composeRule.onNodeWithText("Einkauf", useUnmergedTree = true).assertIsDisplayed()
        // Task 4.4 of shared-list-names: the title shows the symbol too.
        composeRule.onNodeWithContentDescription("Shared by Bob", useUnmergedTree = true).assertIsDisplayed()
        // Choosing triggers a sync, after the choice is stored.
        waitForSyncCalls()
    }

    /** Task 2.3 of navigation-guards: a double tap on the back arrow closes only "Manage lists" (spec navigation). */
    @Test
    fun aDoubleTapOnBackLeavesTheShoppingListOpen() {
        start { chosen("einkauf", "Einkauf") }
        openManageLists()
        waitFor("Einkauf")

        // The second tap reaches the arrow before the screen goes, as a quick double tap does during its slide.
        composeRule.mainClock.autoAdvance = false
        val back = composeRule.onNode(hasContentDescription("Back"))
        back.performClick()
        back.performClick()
        composeRule.mainClock.autoAdvance = true

        waitFor("Nothing on the list", substring = true)
        composeRule.onNode(hasContentDescription("More options")).assertIsDisplayed()
    }

    @Test
    fun creatingAListUsesIt() {
        start()

        openManageLists()
        waitFor("Your Nextcloud has no task lists yet", substring = true)
        composeRule.onNodeWithText("New list", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Name").performTextInput("Drogerie")
        composeRule.onNodeWithText("Create").performClick()

        waitUntil("a list chosen") { runBlocking { app.taskLists.lists().first() }.isNotEmpty() }
        assertEquals(listOf("Drogerie"), app.lists.created)
        assertEquals(listOf("Drogerie"), runBlocking { app.taskLists.lists().first() }.map { it.name })
    }

    @Test
    fun creatingWithoutNetworkSaysSo() {
        start { chosen("einkauf", "Einkauf") }
        app.lists.online = false

        openManageLists()
        waitFor("cannot be loaded", substring = true)

        composeRule.onNodeWithText("Einkauf").assertIsDisplayed()
        assertEquals(0, count(hasText("New list")))
    }

    @Test
    fun aListGoneFromTheAccountIsMarked() {
        start {
            val list = chosen("alt", "Alt")
            lists.remote.clear()
            runBlocking { taskStore.replaceList(list, list.copy(state = TaskListState.GONE)) }
        }

        openManageLists()

        waitFor("No longer in your Nextcloud")
    }

    @Test
    fun stoppingAListWithPendingChangesAsksFirst() {
        start {
            val list = chosen("einkauf", "Einkauf")
            runBlocking {
                tasks.create(list.localId, "Milch")
                tasks.create(list.localId, "Brot")
            }
        }

        openManageLists()
        waitFor("Einkauf")
        composeRule.onAllNodes(isToggleable())[0].performClick()
        waitFor("2 changes that are not uploaded yet", substring = true)
        composeRule.onNodeWithText("Cancel").performClick()

        assertEquals(1, runBlocking { app.taskLists.lists().first() }.size)
        composeRule.onAllNodes(isToggleable())[0].performClick()
        waitFor("Stop using")
        composeRule.onNodeWithText("Stop using").performClick()
        waitUntil("no list chosen") { runBlocking { app.taskLists.lists().first() }.isEmpty() }
    }
}
