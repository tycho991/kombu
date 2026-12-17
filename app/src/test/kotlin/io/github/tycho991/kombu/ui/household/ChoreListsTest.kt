package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 6.1 of household-chores: the area "Household" and choosing the chore list (spec household-chores "Choosing the
 * chore list" and "Changing the chore list asks first", spec shopping-list "Areas of the app", "Switching lists" and
 * "The chore list is not a shopping list").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class ChoreListsTest : HouseholdTestBase() {
    @Test
    fun kombuOpensTheHouseholdWhenItWasUsedLast() {
        start(Area.HOUSEHOLD)

        waitFor("Share the housework")
        composeRule.onNode(hasText("Household") and isSelectable()).assertIsSelected()
    }

    @Test
    fun theFirstOpenExplainsTheChoresAndOffersTheChoice() {
        start(Area.HOUSEHOLD)

        waitFor("Share the housework")
        assertTrue(shown("Kombu keeps your household’s chores in a task list", substring = true))
        click("Choose chore list")
        waitFor("Chore list")
    }

    @Test
    fun choosingASharedListShowsItsChoresAndTheShoppingListDoesNotOfferIt() {
        start(Area.HOUSEHOLD) {
            lists.add("einkauf", "Einkauf")
            lists.add("haushalt_shared_by_sam", "Haushalt", owned = false, ownerName = "Sam")
        }
        click("Choose chore list")
        waitFor("Haushalt")
        // Task 4.3 of shared-list-names: the share symbol instead of a text about sharing; an own list has none.
        composeRule.onNodeWithContentDescription("Shared by Sam", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Shared", substring = true, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onAllNodesWithText("Shared by", substring = true).assertCountEquals(0)

        click("Haushalt")

        waitFor("There are no chores yet", substring = true)
        // Task 4.4 of shared-list-names: the title of the household area shows the symbol too.
        composeRule.onNodeWithContentDescription("Shared by Sam", useUnmergedTree = true).assertIsDisplayed()
        val chosen = runBlocking { app.choreLists.list().first() }
        assertEquals("Haushalt" to TaskListPurpose.CHORES, chosen?.name to chosen?.purpose)
        assertEquals(emptyList<Any>(), runBlocking { app.taskLists.lists().first() })
        waitForSync()
    }

    /** Task 4.4 of shared-list-names: an own chore list shared with others is marked in the title (spec sharing). */
    @Test
    fun anOwnListSharedWithOthersIsMarkedInTheTitle() {
        start(Area.HOUSEHOLD) {
            runBlocking { choreLists.choose(lists.add("haushalt", "Haushalt", sharedByMe = true)) }
        }

        waitFor("There are no chores yet", substring = true)
        composeRule.onNodeWithContentDescription("Shared by you", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aShoppingListIsShownAsSuchAndCannotBeChosen() {
        start(Area.HOUSEHOLD) {
            runBlocking { taskLists.choose(lists.add("einkauf", "Einkauf")) }
            lists.add("haushalt", "Haushalt")
        }
        click("Choose chore list")
        waitFor("Used for shopping")

        composeRule.onNodeWithText("Einkauf").performClick()

        assertTrue(shown("Chore list"))
        assertNull(runBlocking { app.choreLists.list().first() })
    }

    @Test
    fun creatingAListUsesItForTheChores() {
        start(Area.HOUSEHOLD)
        click("Choose chore list")

        click("Create list")
        composeRule.onNodeWithText("Create").performClick()

        click("Not now")
        waitFor("There are no chores yet", substring = true)
        assertEquals(listOf("Household"), app.lists.created)
        assertEquals("Household", runBlocking { app.choreLists.list().first() }?.name)
    }

    @Test
    fun withoutNetworkNothingCanBeChosenOrCreated() {
        start(Area.HOUSEHOLD) {
            lists.add("haushalt", "Haushalt")
            lists.online = false
        }
        click("Choose chore list")

        waitFor("Your lists cannot be loaded because the server cannot be reached.", substring = true)
        assertFalse(shown("Create list"))
        assertFalse(shown("Haushalt"))
        assertNull(runBlocking { app.choreLists.list().first() })
    }

    @Test
    fun changingWithPendingChangesAsksAndKeepsTheListUntilConfirmed() {
        start(Area.HOUSEHOLD) {
            val current = choreList("Haushalt")
            chore(current, "Clean the sink", "Kitchen", today)
            chore(current, "Wipe the hob", "Kitchen", today)
            lists.add("wg", "WG")
        }
        waitFor("Kitchen")
        openMenuItem("Choose chore list")

        click("WG")

        waitFor("2 chores have changes that are not uploaded", substring = true)
        assertEquals("Haushalt", runBlocking { app.choreLists.list().first() }?.name)
        click("Change")
        waitFor("There are no chores yet", substring = true)
        assertEquals("WG", runBlocking { app.choreLists.list().first() }?.name)
        assertTrue(tasks().isEmpty())
    }

    @Test
    fun withOnlyTheChoreListTheShoppingListHasNoList() {
        start(Area.SHOPPING) { choreList("Haushalt") }

        waitFor("Manage lists")
        assertTrue(shown("No list chosen yet", substring = true))
    }

    @Test
    fun manageListsShowsTheChoreListAsUsedForChores() {
        start(Area.SHOPPING) {
            choreList("Haushalt")
            lists.add("einkauf", "Einkauf")
        }
        click("Manage lists")

        waitFor("Used for chores")
        composeRule.onNode(isToggleable() and hasAnyAncestor(hasText("Haushalt"))).assertIsNotEnabled()
        assertEquals(emptyList<Any>(), runBlocking { app.taskLists.lists().first() })
    }
}
