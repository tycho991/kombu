package io.github.tycho991.kombu.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 2.1 of navigation-guards: a tap acts only on the screen on top (spec navigation). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class NavigationGuardsTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var back: OnBackPressedDispatcher? = null

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun aDoubleTapOnARecipeOpensItOnce() {
        val app = apps.create()
        runBlocking { app.shopping.setLastArea(Area.RECIPES) }
        app.insert("""{"name":"Linsensuppe","recipeIngredient":["200 g Linsen"],"recipeInstructions":["Kochen."]}""")
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(app.dependencies) }
        }
        waitFor("Linsensuppe")

        // The second tap reaches the list before it goes, as a quick double tap does while the recipe slides in.
        composeRule.mainClock.autoAdvance = false
        val recipe = composeRule.onNodeWithText("Linsensuppe")
        recipe.performClick()
        recipe.performClick()
        composeRule.mainClock.autoAdvance = true
        waitFor("200 g Linsen")

        checkNotNull(back).onBackPressed()
        waitFor("Search recipes")
        composeRule.waitForIdle()
        assertFalse("back returned to the recipe list", checkNotNull(back).hasEnabledCallbacks())
    }
}
