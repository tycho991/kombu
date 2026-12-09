package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Task 4.5 of meal-plan: read-only and gone plan calendars and the meal conflict view (spec "Read-only and gone plan
 * calendars", "Conflicts on meals").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanNoticesTest : PlanTestBase() {
    @Test
    fun aReadOnlyPlanShowsItsMealsAndSaysThatItCanOnlyBeRead() {
        start {
            val calendar = plan(writable = false)
            event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00")
        }

        waitFor("This plan can only be read. You cannot add, change or remove meals.")
        scrollTo("Linsensuppe")
        assertEquals(0, count(hasContentDescription("Add a meal", substring = true) and hasClickAction()))

        composeRule.onNodeWithText("Linsensuppe").performClick()

        waitFor("The plan can only be read.")
        assertFalse(shown("Save"))
        assertFalse(shown("Remove"))
    }

    @Test
    fun aPlanCalendarNoLongerSharedSaysSoAndOffersToChooseAnother() {
        lateinit var calendar: PlanCalendar
        start { calendar = plan() }
        waitFor("Wednesday, December 2, today")

        // The next sync finds the calendar gone from the account.
        runBlocking { check(app.mealStore.replaceCalendar(calendar, calendar.copy(state = PlanState.GONE))) }

        waitFor("The plan calendar is no longer in your account.")
        click("Choose another")
        waitFor("Plan calendar")
    }

    @Test
    fun aMealMovedOnBothSidesIsMarkedAndItsConflictShowsBothDays() {
        start { movedOnBothSides(plan()) }

        scrollTo("Linsensuppe")
        assertEquals(1, count(hasContentDescription("Conflict")))
        composeRule.onNodeWithText("Linsensuppe").performClick()

        waitFor("Linsensuppe was changed on this device and on the server in different ways.")
        assertTrue(shown("Thursday, December 3, Dinner"))
        assertTrue(shown("Saturday, December 5, Dinner"))
        assertTrue(shown("Keep mine"))
        assertTrue(shown("Take the server's"))
    }

    @Test
    fun takingTheServersVersionPlansTheMealOnSaturday() {
        start { movedOnBothSides(plan()) }
        scrollTo("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        click("Take the server's")

        composeRule.waitUntil(5_000) { meals().single().state == TaskState.SYNCED }
        val meal = meals().single()
        assertNull(meal.local)
        assertNull(meal.conflict)
        assertEquals(saturday, dayOf(meal))
        waitFor("Wednesday, December 2, today")
        scrollTo("Linsensuppe")
        assertEquals(1, count(hasText("Linsensuppe") and inSlot("Dinner on Saturday, December 5")))
    }

    @Test
    fun keepingMineUploadsThursdayOverTheServersVersion() {
        start { movedOnBothSides(plan()) }
        scrollTo("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        click("Keep mine")

        composeRule.waitUntil(5_000) { meals().single().state == TaskState.CHANGED }
        val meal = meals().single()
        assertEquals("\"2\"", meal.baseEtag)
        assertEquals(thursday, dayOf(meal))
        waitForSync()
    }

    private val thursday = LocalDate.of(2026, 12, 3)
    private val saturday = LocalDate.of(2026, 12, 5)

    /** Friday's `Linsensuppe`, moved to Thursday here and to Saturday by another member. */
    private fun io.github.tycho991.kombu.ui.TestApp.movedOnBothSides(calendar: PlanCalendar) {
        val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
        val base = VEvent.create("linsen", "Linsensuppe", at("2026-12-04T18:30"), at("2026-12-04T19:00"), clock)
        fun movedTo(day: String) = VEvent.parse(base.toIcs(), clock)!!.apply {
            setTime(at("${day}T18:30"), at("${day}T19:00"))
        }.toIcs()
        runBlocking {
            mealStore.insert(
                LocalMeal(
                    calendarId = calendar.localId,
                    href = "${calendar.href}linsen.ics",
                    base = base.toIcs(),
                    baseEtag = "\"1\"",
                    local = movedTo("2026-12-03"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = movedTo("2026-12-05"),
                    serverEtag = "\"2\"",
                ),
            )
        }
    }

    private fun dayOf(meal: LocalMeal): LocalDate =
        VEvent.parse(meal.shown!!)!!.times(berlin)!!.start.atZone(berlin).toLocalDate()

    private fun count(matcher: SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
    }
}
