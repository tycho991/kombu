package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.recipes.SyncProblem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Task 4.3 of meal-plan: the week view (spec meal-plan, "Week view", "Slot of an event", "Sync status of the plan").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanWeekTest : PlanTestBase() {
    private val friday = wednesday.plusDays(2)

    @Test
    @Config(qualifiers = PlanTestBase.SCREEN_DE)
    fun inGermanTheWeekRunsFromMondayToSundayWithWednesdayMarkedAsToday() {
        start { plan() }

        waitFor("Mittwoch, 2. Dezember, heute")
        scrollTo("Montag, 30. November")
        assertFalse(shown("Sonntag, 29. November"))
        scrollTo("Sonntag, 6. Dezember")
        assertFalse(shown("Montag, 7. Dezember"))
    }

    @Test
    @Config(qualifiers = SMALL_SCREEN)
    fun onASmallScreenTheWeekOpensWithTodayInView() {
        start { plan() }

        // Wednesday is the fourth day of an American week, below the screen's end without scrolling.
        waitFor("Wednesday, December 2, today")
        composeRule.onNodeWithText("Wednesday, December 2, today").assertIsDisplayed()
    }

    @Test
    fun theNextWeekShowsItsSevenDaysWithTheirMeals() {
        start {
            plan()
            runBlocking { meals.add(wednesday.plusWeeks(1), MealSlot.DINNER, "Linsensuppe") }
        }
        waitFor("Wednesday, December 2, today")
        assertFalse(shown("Linsensuppe"))

        composeRule.onNodeWithContentDescription("Next week").performClick()

        // English without a region is American English, whose weeks start on Sunday.
        waitFor("Sunday, December 6")
        assertTrue(shown("Dec 6 – Dec 12"))
        scrollTo("Linsensuppe")
        assertEquals(1, count(hasText("Linsensuppe") and inSlot("Dinner on Wednesday, December 9")))
        scrollTo("Saturday, December 12")
    }

    @Test
    fun theWeeksStayWithinTheSyncedPeriod() {
        start { plan() }
        waitFor("Wednesday, December 2, today")
        val previous = composeRule.onNodeWithContentDescription("Previous week")

        // The synced period starts eight weeks before the current one.
        repeat(8) { previous.assertIsEnabled().performClick() }

        waitFor("Sunday, October 4")
        previous.assertIsNotEnabled()
        composeRule.onNodeWithText("Today").performClick()
        waitFor("Wednesday, December 2, today")
    }

    @Test
    fun pullingTheWeekDownSyncsAtOnce() {
        start { plan() }
        waitFor("Wednesday, December 2, today")

        composeRule.onNodeWithText("Wednesday, December 2, today")
            .performTouchInput { swipeDown(startY = centerY, endY = centerY + PULL) }

        composeRule.waitUntil(5_000) { "syncNow" in app.sync.calls.toList() }
    }

    @Test
    fun aSlotShowsAllItsMeals() {
        start {
            plan()
            runBlocking {
                meals.add(friday, MealSlot.DINNER, "Linsensuppe")
                meals.add(friday, MealSlot.DINNER, "Brot")
            }
        }
        scrollTo("Brot")

        val dinner = inSlot("Dinner on Friday, December 4")
        assertEquals(1, count(hasText("Linsensuppe") and dinner))
        assertEquals(1, count(hasText("Brot") and dinner))
    }

    @Test
    fun anEventFromAnotherAppShowsInTheNearestSlotAndKeepsItsTime() {
        start {
            val calendar = plan()
            event(calendar, "brunch", "Brunch", "2026-12-04T10:30", "2026-12-04T12:00")
        }
        scrollTo("Brunch")

        assertEquals(1, count(hasText("Brunch") and inSlot("Lunch on Friday, December 4")))
        val times = VEvent.parse(meals().single().shown!!)!!.times(berlin)!!
        assertEquals(LocalTime.of(10, 30), times.start.atZone(berlin).toLocalTime())
        assertEquals(LocalTime.of(12, 0), times.end.atZone(berlin).toLocalTime())
    }

    @Test
    fun anAllDayEventShowsAboveTheSlotsOfItsDay() {
        start {
            val calendar = plan()
            foreign(calendar, "grill", "SUMMARY:Grillfest", "DTSTART;VALUE=DATE:20261205", "DTEND;VALUE=DATE:20261206")
        }
        scrollTo("Grillfest")

        assertEquals(0, count(hasText("Grillfest") and inSlot("Add a meal")))
        val top = { matcher: androidx.compose.ui.test.SemanticsMatcher ->
            composeRule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        }
        val day = top(hasText("Saturday, December 5"))
        val event = top(hasText("Grillfest"))
        val breakfast = top(hasContentDescription("Add a meal: Breakfast on Saturday, December 5"))
        assertTrue("$day < $event < $breakfast", event in day..breakfast)
    }

    @Test
    fun aRecurringEventShowsEveryFridayMarkedAndOffersNoChange() {
        start {
            val calendar = plan()
            foreign(
                calendar,
                "pizza",
                "SUMMARY:Pizza",
                "DTSTART:20261127T180000Z",
                "DTEND:20261127T190000Z",
                "RRULE:FREQ=WEEKLY",
            )
        }
        scrollTo("Pizza")
        assertEquals(1, count(hasText("Pizza") and inSlot("Dinner on Friday, December 4")))
        assertEquals(1, count(hasContentDescription("Repeats")))

        composeRule.onNodeWithContentDescription("Next week").performClick()
        waitFor("Sunday, December 6")
        scrollTo("Pizza")
        assertEquals(1, count(hasText("Pizza") and inSlot("Dinner on Friday, December 11")))

        composeRule.onNodeWithText("Pizza").performClick()

        waitFor("This meal repeats. Change it in your calendar app.")
        assertFalse(shown("Save"))
        assertFalse(shown("Remove"))
        assertEquals(0, count(hasContentDescription("More servings")))
    }

    @Test
    fun twoMealsPlannedOfflineTurnTheLightYellowAndItsSheetCountsThem() {
        plannedOffline(
            light = "Sync: Offline · 2 changes waiting. Show details.",
            sheet = "2 changes are not uploaded yet.",
        )
    }

    @Test
    @Config(qualifiers = PlanTestBase.SCREEN_DE)
    fun inGermanTwoMealsPlannedOfflineTurnTheLightYellowAndItsSheetCountsThem() {
        plannedOffline(
            light = "Abgleich: Offline · 2 Änderungen warten. Details zeigen.",
            sheet = "2 Änderungen sind noch nicht hochgeladen.",
        )
    }

    private fun plannedOffline(light: String, sheet: String) {
        start {
            plan()
            runBlocking {
                meals.add(friday, MealSlot.DINNER, "Linsensuppe")
                meals.add(friday.plusDays(1), MealSlot.LUNCH, "Reste")
                mealStore.recordProblem(SyncProblem.Offline)
            }
        }

        composeRule.waitUntil(5_000) { description() == light }
        composeRule.onNode(hasContentDescription(light)).performClick()

        waitFor(sheet)
    }

    /** What the status light tells a screen reader. */
    private fun description(): String? = composeRule
        .onAllNodes(
            hasContentDescription("Sync:", substring = true) or hasContentDescription("Abgleich:", substring = true),
        )
        .fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun count(matcher: androidx.compose.ui.test.SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
    }

    private companion object {
        /** Further than the refresh threshold of the pull. */
        const val PULL = 600f
    }
}
