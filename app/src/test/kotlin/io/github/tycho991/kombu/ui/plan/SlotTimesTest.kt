package io.github.tycho991.kombu.ui.plan

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.SlotTimes
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

/** Task 4.6 of meal-plan: the meal-times screen (spec "Slot times", "Changing the slot times"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class SlotTimesTest : PlanTestBase() {
    @Before
    fun use24Hours() {
        Settings.System.putString(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.System.TIME_12_24,
            "24",
        )
    }

    @Test
    fun theOwnerMovesDinnerTo19AndOnlyTheDescriptionLineChanges() {
        lateinit var planned: LocalMeal
        start {
            val calendar = plan(description = "Unser Essensplan")
            planned = event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00")
        }
        openMenuItem("Meal times")
        waitFor("18:30")

        setTime(of = "Dinner", hour = "19", minute = "00")
        waitFor("19:00")
        composeRule.onNode(hasText("Save") and hasClickAction()).performClick()

        waitFor("Wednesday, December 2, today")
        val description = app.calendars.descriptions.single()
        assertEquals(listOf("Unser Essensplan", "Kombu meal times: 08:00, 12:30, 19:00"), description.lines())
        val slots = runBlocking { app.planCalendars.calendar().first()!!.slots }
        assertEquals(SlotTimes(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(19, 0)), slots)
        assertEquals(planned, meals().single())
        assertEquals(TaskState.SYNCED, meals().single().state)
    }

    @Test
    fun timesOutOfOrderCannotBeSaved() {
        start { plan() }
        openMenuItem("Meal times")
        waitFor("12:30")

        setTime(of = "Lunch", hour = "07", minute = "30")

        waitFor("Breakfast must be before lunch, and lunch before dinner.")
        composeRule.onNode(hasText("Save") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun forASharedCalendarTheTimesAreShownAndOnlyTheOwnerMayChangeThem() {
        start { plan(owned = false) }
        openMenuItem("Meal times")

        waitFor("Only the owner of the plan calendar can change the meal times.")
        assertTrue(shown("08:00"))
        assertTrue(shown("12:30"))
        assertTrue(shown("18:30"))
        assertFalse(shown("Save"))
        assertEquals(0, composeRule.onAllNodes(hasText("Dinner") and hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun withoutNetworkTheOldTimesStayAndTheScreenSaysWhy() {
        start {
            plan()
            calendars.online = false
        }
        openMenuItem("Meal times")
        waitFor("18:30")

        setTime(of = "Dinner", hour = "19", minute = "00")
        composeRule.onNode(hasText("Save") and hasClickAction()).performClick()

        waitFor("The server cannot be reached. The meal times were not changed.")
        assertEquals(SlotTimes.DEFAULT, runBlocking { app.planCalendars.calendar().first()!!.slots })
        assertTrue(app.calendars.descriptions.isEmpty())
    }

    /** Opens the time of the slot [of] and types [hour] and [minute]. */
    private fun setTime(of: String, hour: String, minute: String) {
        composeRule.onNode(hasText(of) and hasClickAction()).performClick()
        waitFor("OK")
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement(hour)
        fields[1].performTextReplacement(minute)
        composeRule.onNodeWithText("OK").performClick()
        waitForGone("OK")
    }
}
