package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
 * Tasks 4.3 and 4.4 of list-sharing on the plan calendar choice (spec sharing, "Sharing a list from Kombu" and "Sharing
 * a new list").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanCalendarSharingTest : PlanTestBase() {
    @Test
    fun anOwnCalendarOffersSharingAndOneOfAnotherAccountOrAReadOnlyOneDoesNot() {
        start {
            calendars.add("essensplan", "Essensplan")
            calendars.add("termine_shared_by_sam", "Termine", owned = false, ownerName = "Sam")
            // Nextcloud's contact birthdays calendar: owned by the account, but read-only (task 5.3).
            calendars.add("contact_birthdays", "Birthdays", writable = false)
        }
        click("Choose plan calendar")
        waitFor("Essensplan")
        waitFor("Birthdays")

        composeRule.onAllNodesWithContentDescription("Share Termine").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Share Birthdays").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Share Essensplan").performClick()

        waitFor("Share “Essensplan”")
    }

    @Test
    fun anUnnamedCalendarIsSharedAsACalendar() {
        start { calendars.add("plan", null) }
        click("Choose plan calendar")
        waitFor("Unnamed calendar")

        composeRule.onNodeWithContentDescription("Share Unnamed calendar").performClick()

        waitFor("Share “Unnamed calendar”")
    }

    @Test
    fun aNewCalendarCanBeSharedRightAwayAndBackLeadsToThePlan() {
        start()
        click("Choose plan calendar")
        click("Create calendar")
        click("Create")

        click("Share")
        waitFor("Share “Meal plan”")
        assertEquals("Meal plan", runBlocking { app.planCalendars.calendar().first() }?.name)
        composeRule.onNodeWithContentDescription("Back").performClick()

        waitFor("Today")
        assertFalse(shown("Plan calendar"))
    }

    @Test
    fun aNewCalendarSkippedForSharingIsUsedAndSharedWithNobody() {
        start()
        click("Choose plan calendar")
        click("Create calendar")
        click("Create")

        click("Not now")

        waitFor("Today")
        assertEquals("Meal plan", runBlocking { app.planCalendars.calendar().first() }?.name)
        assertTrue(app.sharingApi.shares.isEmpty())
    }
}
