package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.meals.MealSlot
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

/** Task 4.2 of meal-plan: choosing, creating and stopping the plan calendar (spec "Choosing the plan calendar"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanCalendarsTest : PlanTestBase() {
    @Test
    fun theFirstOpenExplainsThePlanAndOffersTheChoice() {
        start()

        waitFor("Plan your meals together")
        assertTrue(shown("Kombu keeps the plan in a calendar", substring = true))
        click("Choose plan calendar")
        waitFor("Plan calendar")
    }

    @Test
    fun choosingASharedCalendarShowsItsMeals() {
        start {
            calendars.add("privat", "Termine")
            calendars.add("essensplan_shared_by_sam", "Essensplan", owned = false, ownerName = "Sam")
        }
        click("Choose plan calendar")
        waitFor("Essensplan")
        // Task 4.3 of shared-list-names: the share symbol instead of a text about sharing; an own calendar has none.
        composeRule.onNodeWithContentDescription("Shared by Sam", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Shared", substring = true, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onAllNodesWithText("Shared by", substring = true).assertCountEquals(0)

        click("Essensplan")

        waitFor("Wednesday, December 2, today")
        // Task 4.4 of shared-list-names: the title of the plan area shows the symbol too.
        composeRule.onNodeWithContentDescription("Shared by Sam", useUnmergedTree = true).assertIsDisplayed()
        val chosen = runBlocking { app.planCalendars.calendar().first() }
        assertEquals("Essensplan", chosen?.name)
        waitForSync()
    }

    @Test
    fun creatingACalendarUsesItWithTheDefaultTimes() {
        start()
        click("Choose plan calendar")

        click("Create calendar")
        composeRule.onNodeWithText("Create").performClick()

        click("Not now")
        waitFor("Today")
        assertEquals(listOf("Meal plan"), app.calendars.created)
        assertEquals(listOf("Kombu meal times: 08:00, 12:30, 18:30"), app.calendars.descriptions)
        assertTrue(meals().isEmpty())
    }

    @Test
    fun withoutNetworkNothingCanBeChosenOrCreated() {
        start {
            calendars.add("essensplan", "Essensplan")
            calendars.online = false
        }
        click("Choose plan calendar")

        waitFor("Your calendars cannot be loaded because the server cannot be reached.", substring = true)
        assertFalse(shown("Create calendar"))
        assertFalse(shown("Essensplan"))
        assertNull(runBlocking { app.planCalendars.calendar().first() })
    }

    @Test
    fun changingWithPendingChangesAsksAndKeepsTheCalendarUntilConfirmed() {
        start {
            val current = plan("Essensplan")
            calendars.add("neu", "Neuer Plan")
            runBlocking {
                meals.add(wednesday.plusDays(2), MealSlot.DINNER, "Linsensuppe")
                meals.add(wednesday.plusDays(3), MealSlot.LUNCH, "Reste")
            }
            check(current.name == "Essensplan")
        }
        scrollTo("Linsensuppe")
        openMenuItem("Choose plan calendar")

        click("Neuer Plan")

        waitFor("2 meals have changes that are not uploaded", substring = true)
        assertEquals("Essensplan", runBlocking { app.planCalendars.calendar().first()?.name })
        click("Change")
        waitFor("Today")
        assertEquals("Neuer Plan", runBlocking { app.planCalendars.calendar().first()?.name })
        assertTrue(meals().isEmpty())
    }

    @Test
    fun stoppingWithoutPendingChangesGoesBackToTheExplanation() {
        start { plan() }
        openMenuItem("Choose plan calendar")

        click("Stop using the plan calendar")

        waitFor("Plan your meals together")
        assertNull(runBlocking { app.planCalendars.calendar().first() })
    }
}
