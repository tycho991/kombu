package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 4.3 and 4.4 of list-sharing on the chore list choice (spec sharing, "Sharing a list from Kombu" and "Sharing a
 * new list").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class ChoreListSharingTest : HouseholdTestBase() {
    @Test
    fun aListOfAnotherAccountOrAReadOnlyListOffersNoSharingAndAnOwnListDoes() {
        start(Area.HOUSEHOLD) {
            lists.add("haushalt_shared_by_sam", "Haushalt", owned = false, ownerName = "Sam")
            lists.add("putzen", "Putzen")
            lists.add("vorlage", "Vorlage", writable = false)
        }
        click("Choose chore list")
        waitFor("Putzen")
        waitFor("Vorlage")

        composeRule.onAllNodesWithContentDescription("Share Haushalt").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Share Vorlage").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Share Putzen").performClick()

        waitFor("Share “Putzen”")
        assertTrue(runBlocking { app.choreLists.list().first() } == null)
    }

    /** Task 3.4 of tag-scan-keeps-screens: back from sharing keeps the lists, also when reading them again fails. */
    @Test
    fun backFromSharingKeepsTheListsWhenTheReloadFails() {
        start(Area.HOUSEHOLD) { lists.add("putzen", "Putzen") }
        click("Choose chore list")
        waitFor("Putzen")
        composeRule.onNodeWithContentDescription("Share Putzen").performClick()
        waitFor("Share “Putzen”")

        app.lists.online = false
        composeRule.onNodeWithContentDescription("Back").performClick()

        waitFor("Putzen")
        composeRule.waitForIdle()
        assertTrue(shown("Putzen"))
        assertEquals(1, count(hasContentDescription("Share Putzen")))
    }

    @Test
    fun aNewChoreListCanBeSharedRightAwayAndBackLeadsToTheHousehold() {
        start(Area.HOUSEHOLD)
        click("Choose chore list")
        click("Create list")
        click("Create")

        click("Share")
        waitFor("Share “Household”")
        assertEquals("Household", runBlocking { app.choreLists.list().first() }?.name)
        composeRule.onNodeWithContentDescription("Back").performClick()

        waitFor("There are no chores yet", substring = true)
        assertEquals(0, count(hasContentDescription("Share Household")))
    }

    @Test
    fun aNewChoreListSkippedForSharingIsUsedAndSharedWithNobody() {
        start(Area.HOUSEHOLD)
        click("Choose chore list")
        click("Create list")
        click("Create")

        waitFor("Share “Household” now?")
        click("Not now")

        waitFor("There are no chores yet", substring = true)
        assertEquals("Household", runBlocking { app.choreLists.list().first() }?.name)
        assertTrue(app.sharingApi.shares.isEmpty())
        assertFalse(shown("Share “Household”"))
    }
}
