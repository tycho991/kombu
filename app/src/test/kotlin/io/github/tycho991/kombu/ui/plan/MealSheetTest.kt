package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

/** Task 4.4 of meal-plan: the meal sheet (spec "Adding a meal", "Changing and moving a meal", "Removing a meal"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class MealSheetTest : PlanTestBase() {
    private val friday = wednesday.plusDays(2)

    @Test
    fun aRecipeIsPlannedWithItsServingsChangedAndUploadedWithTheNextSync() {
        start {
            plan()
            recipe("Linsensuppe", servings = 4)
            recipe("Erbsensuppe", servings = 2)
        }
        slot("Add a meal: Dinner on Friday, December 4").performClick()

        composeRule.onNodeWithText("Recipe or meal").performTextInput("Linsen")
        click("Linsensuppe")
        waitFor("Recipe: Linsensuppe")
        assertTrue(shown("4"))
        repeat(2) { composeRule.onNodeWithContentDescription("More servings").performClick() }
        waitFor("6")
        planButton().performClick()

        waitFor("6 servings")
        assertEquals(1, count(hasText("Linsensuppe") and inSlot("Dinner on Friday, December 4")))
        val meal = meals().single()
        assertEquals(TaskState.CREATED, meal.state)
        val event = event(meal)
        assertEquals(6, event.servings)
        assertEquals("rLinsensuppe", event.recipe())
        assertEquals(LocalTime.of(18, 30), start(event))
        waitForSync()
    }

    @Test
    fun freeTextIsPlannedWithoutRecipe() {
        start { plan() }
        slot("Add a meal: Lunch on Saturday, December 5").performClick()

        composeRule.onNodeWithText("Recipe or meal").performTextInput("Reste")
        planButton().performClick()

        waitForGone("Recipe or meal")
        waitFor("Reste")
        assertEquals(1, count(hasText("Reste") and inSlot("Lunch on Saturday, December 5")))
        val event = event(meals().single())
        assertEquals("Reste", event.summary)
        assertNull(event.recipe())
        assertNull(event.servings)
    }

    @Test
    fun aRecipeWithoutServingsIsPlannedWithoutAndServingsCanBeSet() {
        start {
            plan()
            recipe("Brotzeit")
        }
        slot("Add a meal: Dinner on Friday, December 4").performClick()
        composeRule.onNodeWithText("Recipe or meal").performTextInput("Brot")
        click("Brotzeit")

        waitFor("None")
        composeRule.onNode(hasContentDescription("More servings") and isEnabled()).assertExists()
        planButton().performClick()

        waitForGone("Recipe: Brotzeit")
        assertNull(event(meals().single()).servings)
    }

    @Test
    fun movingToThursdaysLunchPlansItAtTheLunchTime() {
        start {
            val calendar = plan()
            event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00")
        }
        scrollTo("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        composeRule.onNodeWithContentDescription("Day before").performClick()
        waitFor("Thu, Dec 3")
        composeRule.onNode(hasText("Lunch") and isSelectable()).performClick()
        composeRule.onNodeWithText("Save").performClick()

        composeRule.waitUntil(5_000) { meals().single().state == TaskState.CHANGED }
        val event = event(meals().single())
        assertEquals(LocalDate.of(2026, 12, 3), event.times(berlin)!!.start.atZone(berlin).toLocalDate())
        assertEquals(LocalTime.of(12, 30), start(event))
        assertEquals(LocalTime.of(13, 0), event.times(berlin)!!.end.atZone(berlin).toLocalTime())
        assertEquals(1, count(hasText("Linsensuppe") and inSlot("Lunch on Thursday, December 3")))
    }

    @Test
    fun changingTheServingsShowsThemAndUploadsTheChange() {
        start {
            val calendar = plan()
            event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00") {
                setServings(6, "6 servings")
            }
        }
        scrollTo("6 servings")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        repeat(4) { composeRule.onNodeWithContentDescription("Fewer servings").performClick() }
        waitFor("2")
        composeRule.onNodeWithText("Save").performClick()

        waitFor("2 servings")
        val meal = meals().single()
        assertEquals(TaskState.CHANGED, meal.state)
        assertEquals(2, event(meal).servings)
        waitForSync()
    }

    @Test
    fun anUndoneRemovalBringsTheMealBackAndUploadsNothing() {
        start {
            val calendar = plan()
            event(calendar, "reste", "Reste", "2026-12-05T12:30", "2026-12-05T13:00")
        }
        scrollTo("Reste")
        composeRule.onNodeWithText("Reste").performClick()

        click("Remove")
        waitFor("Reste removed")
        composeRule.onNodeWithText("Undo").performClick()

        waitForGone("Reste removed")
        assertEquals(1, count(hasText("Reste") and inSlot("Lunch on Saturday, December 5")))
        val meal = meals().single()
        assertEquals(TaskState.SYNCED, meal.state)
        assertNull(meal.local)
        assertTrue("afterLocalChange" !in app.sync.calls)
    }

    @Test
    fun aRemovalIsStoredWhenTheUserLeavesForAnotherAreaDuringTheUndoOffer() {
        start {
            val calendar = plan()
            event(calendar, "reste", "Reste", "2026-12-05T12:30", "2026-12-05T13:00")
        }
        scrollTo("Reste")
        composeRule.onNodeWithText("Reste").performClick()
        click("Remove")
        waitFor("Reste removed")

        click("Shopping")

        composeRule.waitUntil(5_000) { meals().single().state == TaskState.DELETED }
    }

    @Test
    fun aMealGoneWhileItsDetailsAreOpenIsNotSavedAndTheNoticeSaysWhy() {
        lateinit var reste: LocalMeal
        start {
            val calendar = plan()
            reste = event(calendar, "reste", "Reste", "2026-12-05T12:30", "2026-12-05T13:00")
        }
        scrollTo("Reste")
        composeRule.onNodeWithText("Reste").performClick()
        waitFor("Save")

        // A sync removes the meal, removed by another member.
        runBlocking { check(app.mealStore.remove(reste)) }
        composeRule.onNodeWithContentDescription("More servings").performClick()
        composeRule.onNodeWithText("Save").performClick()

        waitFor("Reste was not saved because it no longer exists.")
        assertTrue(meals().isEmpty())
    }

    private fun event(meal: LocalMeal): VEvent = checkNotNull(VEvent.parse(checkNotNull(meal.shown)))

    private fun start(event: VEvent): LocalTime = event.times(berlin)!!.start.atZone(berlin).toLocalTime()

    /** The sheet's "Plan" button, not the area "Plan" in the navigation bar. */
    private fun planButton() = composeRule.onNode(hasText("Plan") and hasClickAction() and !isSelectable())

    private fun count(matcher: SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
    }
}
