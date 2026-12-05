package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.testCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 5.1 and 5.2 of meal-plan: a meal's recipe at the meal's servings, and planning from the recipe view (spec
 * "Opening a meal's recipe", "Planning from the recipe view").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanRecipeTest : PlanTestBase() {
    @Test
    fun aMealForSixOpensTheRecipeAndCookingModeAtSixServings() {
        start {
            recipe("Linsensuppe", servings = 4, ingredient = "200 g Linsen")
            val calendar = plan()
            event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00") {
                setRecipe("rLinsensuppe", testCredentials.server.url)
                setServings(6, "6 servings")
            }
        }
        scrollTo("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        click("Open recipe")

        waitFor("6 servings")
        assertTrue(shown("300 g Linsen"))
        composeRule.onNode(hasContentDescription("Cook")).performClick()
        waitFor("Start cooking")
        assertTrue(shown("6 servings"))
        assertTrue(shown("300 g Linsen"))
    }

    @Test
    fun aMealWhoseRecipeIsGoneSaysSoAndOffersNoRecipeView() {
        start {
            val calendar = plan()
            event(calendar, "linsen", "Linsensuppe", "2026-12-04T18:30", "2026-12-04T19:00") {
                setRecipe("rGeloescht", testCredentials.server.url)
            }
        }
        scrollTo("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()

        waitFor("The recipe is not available on this device.")
        assertFalse(shown("Open recipe"))
    }

    @Test
    fun aRecipePlannedForSundaysBreakfastShowsThereWithItsServings() {
        start(Area.RECIPES) {
            plan()
            recipe("Pfannkuchen", servings = 2)
        }
        click("Pfannkuchen")
        waitFor("2 servings")
        composeRule.onNodeWithContentDescription("More servings").performClick()
        waitFor("3 servings")

        composeRule.onNodeWithContentDescription("Plan this recipe").performClick()
        waitFor("Plan Pfannkuchen")
        // The slots stand below the calendar, not over the dialog's title (found on a device).
        val title = composeRule.onNodeWithText("Plan Pfannkuchen").getUnclippedBoundsInRoot()
        val breakfast = composeRule.onNode(hasText("Breakfast") and isSelectable()).getUnclippedBoundsInRoot()
        assertTrue(breakfast.top > title.bottom)
        composeRule.onNode(hasText("December 6", substring = true) and hasClickAction()).performClick()
        composeRule.onNode(hasText("Breakfast") and isSelectable()).performClick()
        assertTrue(shown("For 3 servings"))
        composeRule.onNode(hasText("Plan") and hasClickAction()).performClick()

        waitFor("Pfannkuchen planned: Breakfast on Sunday, December 6")
        val event = VEvent.parse(meals().single().shown!!)!!
        assertEquals(3, event.servings)
        assertEquals("rPfannkuchen", event.recipe(testCredentials.server.url))
        waitForSync()
        click("Show")

        waitFor("Sunday, December 6")
        assertEquals(1, count(hasText("Pfannkuchen") and inSlot("Breakfast on Sunday, December 6")))
        assertTrue(shown("3 servings"))
    }

    @Test
    @Config(qualifiers = PlanTestBase.SMALL_SCREEN)
    fun showAfterPlanningBringsThePlannedDayIntoView() {
        start(Area.RECIPES) {
            plan()
            recipe("Pfannkuchen", servings = 2)
        }
        click("Pfannkuchen")
        composeRule.onNodeWithContentDescription("Plan this recipe").performClick()
        waitFor("Plan Pfannkuchen")
        composeRule.onNode(hasText("December 12", substring = true) and hasClickAction()).performClick()
        composeRule.onNode(hasText("Plan") and hasClickAction()).performScrollTo().performClick()
        waitFor("Pfannkuchen planned: Dinner on Saturday, December 12")
        waitForSync()

        click("Show")

        waitFor("Saturday, December 12")
        composeRule.onNodeWithText("Saturday, December 12").assertIsDisplayed()
    }

    @Test
    fun withoutAPlanCalendarPlanningSaysSoAndOffersToChooseOne() {
        start(Area.RECIPES) { recipe("Pfannkuchen", servings = 2) }
        click("Pfannkuchen")
        waitFor("2 servings")

        composeRule.onNodeWithContentDescription("Plan this recipe").performClick()

        waitFor("There is no plan calendar yet.")
        assertFalse(shown("Plan Pfannkuchen"))
        click("Choose")
        waitFor("Plan calendar")
    }

    private fun count(matcher: SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
    }
}
