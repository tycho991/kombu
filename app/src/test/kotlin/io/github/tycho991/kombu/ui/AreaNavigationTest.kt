package io.github.tycho991.kombu.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 2.1 of shopping-list: the navigation bar switches between the areas, Kombu opens the area used last, and
 * inner screens keep the full screen (spec shopping-list "Areas of the app", recipe-browsing "Shopping used last").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class AreaNavigationTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var back: OnBackPressedDispatcher? = null

    private fun show(area: Area = Area.RECIPES, link: AppLink? = null): TestApp {
        val app = apps.create()
        runBlocking { app.shopping.setLastArea(area) }
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(app.dependencies, link = link) }
        }
        return app
    }

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun barItem(label: String) = composeRule.onNode(hasText(label) and isSelectable())

    @Test
    fun kombuOpensTheShoppingListWhenItWasUsedLast() {
        show(Area.SHOPPING)

        waitFor("Shopping list")
        barItem("Shopping").assertIsSelected()
        assertFalse("back leaves the app at an area root", checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun theFirstStartOpensTheRecipes() {
        apps.create().let { app ->
            composeRule.setContent { KombuTheme { KombuApp(app.dependencies) } }
        }

        waitFor("Search recipes")
        barItem("Recipes").assertIsSelected()
    }

    @Test
    fun theBarSwitchesAreasAndRemembersTheLastOne() {
        val app = show(Area.RECIPES)
        waitFor("Search recipes")

        barItem("Shopping").performClick()
        waitFor("Shopping list")
        assertEquals(Area.SHOPPING, runBlocking { app.shopping.lastArea.first() })

        barItem("Recipes").performClick()
        waitFor("Search recipes")
        assertEquals(Area.RECIPES, runBlocking { app.shopping.lastArea.first() })
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun innerScreensHideTheBar() {
        val app = show(Area.RECIPES)
        app.insert("""{"name":"Linsensuppe","recipeIngredient":["200 g Linsen"],"recipeInstructions":["Kochen."]}""")
        waitFor("Linsensuppe")

        composeRule.onNodeWithText("Linsensuppe").performClick()
        composeRule.waitUntil(
            5_000,
        ) { composeRule.onAllNodes(hasText("200 g Linsen", substring = true)).fetchSemanticsNodes().isNotEmpty() }

        assertEquals(
            0,
            composeRule.onAllNodes(
                hasText("Shopping") and isSelectable(),
            ).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun kombuOpensThePlanWhenItWasUsedLast() {
        show(Area.PLAN)

        waitFor("Plan your meals together")
        barItem("Plan").assertIsSelected()
        assertFalse("back leaves the app at an area root", checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun thePlanSitsBetweenRecipesAndShoppingAndIsRemembered() {
        val app = show(Area.RECIPES)
        waitFor("Search recipes")

        val labels = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        assertEquals(listOf("Recipes", "Plan", "Shopping", "Household"), labels)
        barItem("Plan").performClick()
        waitFor("Plan your meals together")
        assertEquals(Area.PLAN, runBlocking { app.shopping.lastArea.first() })
    }

    @Test
    fun cookingHidesTheBarUntilTheRecipeList() {
        val app = show(Area.RECIPES)
        app.insert(
            """{"name":"Linsensuppe","recipeYield":4,"recipeIngredient":["200 g Linsen"],""" +
                """"recipeInstructions":["Kochen."]}""",
        )
        waitFor("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasContentDescription("Cook")).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNode(hasContentDescription("Cook")).performClick()
        waitFor("Start cooking")

        assertEquals(0, composeRule.onAllNodes(hasText("Plan") and isSelectable()).fetchSemanticsNodes().size)
        checkNotNull(back).onBackPressed()
        checkNotNull(back).onBackPressed()
        waitFor("Search recipes")
        barItem("Plan").assertExists()
    }

    @Test
    fun aSharedRecipeOpensTheEditorAlsoFromTheShoppingArea() {
        show(Area.SHOPPING, link = AppLink.Import("Pfannkuchen\n\nZUTATEN\n• 200 g Mehl"))

        waitFor("Pfannkuchen")
        assertEquals(0, composeRule.onAllNodes(hasText("Shopping list")).fetchSemanticsNodes().size)
    }
}
