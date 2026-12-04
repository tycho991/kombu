package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.testCredentials
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 5.3 of meal-plan: the planned meals of some days on a shopping list (spec recipe-shopping, "Adding planned
 * meals", "Rows for planned meals"). The device stands on Wednesday; the shown week ends on Saturday.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanShoppingTest : PlanTestBase() {
    @Test
    fun theRestOfTheWeekListsTheIngredientsOfItsPlannedRecipes() {
        start {
            recipe("Linsensuppe", servings = 4, ingredient = "200 g Linsen")
            recipe("Pfannkuchen", servings = 2, ingredient = "200 g Mehl")
            recipe("Brot", ingredient = "500 g Roggenmehl")
            val calendar = plan()
            meal(calendar, "Linsensuppe", "2026-12-03T18:30")
            meal(calendar, "Pfannkuchen", "2026-12-05T08:00")
            meal(calendar, "Brot", "2026-12-01T18:30")
        }

        shopForTheShownDays()

        waitFor("For: Linsensuppe, Pfannkuchen")
        assertTrue(shown("Linsen"))
        assertTrue(shown("Mehl"))
        assertFalse(shown("Roggenmehl"))
    }

    @Test
    fun daysWithoutAPlannedRecipeSaySoAndOpenNoSheet() {
        start {
            val calendar = plan()
            event(calendar, "reste", "Reste", "2026-12-04T12:30", "2026-12-04T13:00")
        }

        shopForTheShownDays()

        waitFor("The chosen days have no planned recipe.")
        assertFalse(shown("For:", substring = true))
    }

    @Test
    fun twoMealsWithFlourAddUpToOneRowScaledToTheirServings() {
        start {
            recipe("Pfannkuchen", servings = 2, ingredient = "200 g Mehl")
            recipe("Brot", ingredient = "500 g Mehl")
            val calendar = plan()
            meal(calendar, "Pfannkuchen", "2026-12-03T08:00", servings = 4)
            meal(calendar, "Brot", "2026-12-04T18:30")
        }

        shopForTheShownDays()

        waitFor("For: Pfannkuchen, Brot")
        assertTrue(shown("Mehl"))
        // Quantities keep the number and the unit together with a no-break space.
        assertTrue(shown("900\u00A0g"))
    }

    @Test
    fun mealsWithoutRecipeOrWithAMissingRecipeAreNamedAsLeftOut() {
        start {
            recipe("Linsensuppe", servings = 4, ingredient = "200 g Linsen")
            val calendar = plan()
            meal(calendar, "Linsensuppe", "2026-12-03T18:30")
            event(calendar, "reste", "Reste", "2026-12-04T12:30", "2026-12-04T13:00")
            meal(calendar, "Gulasch", "2026-12-05T18:30")
        }

        shopForTheShownDays()

        waitFor("For: Linsensuppe")
        assertTrue(shown("Left out, without recipe: Reste"))
        assertTrue(shown("Left out, recipe not on this device: Gulasch"))
        assertTrue(shown("Linsen"))
    }

    /** A synced meal for the recipe `r<title>`, which need not be on the device. */
    private fun TestApp.meal(calendar: PlanCalendar, title: String, start: String, servings: Int? = null) {
        val begin = at(start)
        event(calendar, title.lowercase(), title, start, begin.plusMinutes(30).toLocalDateTime().toString()) {
            setRecipe("r$title", testCredentials.server.url)
            if (servings != null) setServings(servings, "$servings servings")
        }
    }

    private fun shopForTheShownDays() {
        openMenuItem("Add to shopping list")
        waitFor("Shop for the meals of these days")
        composeRule.onNode(hasText("Continue") and hasClickAction()).performClick()
    }
}
