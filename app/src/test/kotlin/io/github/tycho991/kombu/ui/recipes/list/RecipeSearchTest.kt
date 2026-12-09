package io.github.tycho991.kombu.ui.recipes.list

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.AREA_BAR_TAG
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import io.github.tycho991.kombu.ui.testCredentials
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tasks 5.1 and 5.2 of thumb-reach-layout and 2.2 of unified-input-bar: the search field at the bottom of the recipe
 * list, its symbols of coming functions, and the recipes it suggests from the plan and the cooking history (specs
 * "Search field at the bottom", "Recipe suggestions" and input-bar). The device stands on Wednesday 2026-12-02 in
 * Berlin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class RecipeSearchTest : PlanTestBase() {
    private val suggestionList = hasContentDescription("Suggested recipes")

    private fun start(prepare: TestApp.() -> Unit) = start(Area.RECIPES, prepare)

    private fun TestApp.cooked(localId: Long, daysAgo: Long) = runBlocking {
        recipes.recordCooking(localId, now - daysAgo * DAY)
    }

    private fun waitFor(text: String) = composeRule.waitUntil(WAIT) {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    /** The texts of the suggested recipes, from top to bottom. */
    private fun suggestions(): List<String> = composeRule
        .onAllNodes(hasClickAction() and hasAnyAncestor(suggestionList))
        .fetchSemanticsNodes()
        .sortedBy { it.positionInRoot.y }
        .map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty() }

    private fun waitForSuggestions(wanted: List<String>) = composeRule.waitUntil(WAIT) { suggestions() == wanted }

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun focusTheSearch() {
        composeRule.onNode(hasSetTextAction()).requestFocus()
        composeRule.waitForIdle()
    }

    @Test
    fun searchAtTheBottom() {
        start {
            insert("""{"name":"Dal","recipeCategory":"Curry"}""", remoteId = "rDal")
            recipe("Linsensuppe")
        }
        waitFor("Linsensuppe")

        val field = composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithTag(AREA_BAR_TAG).getUnclippedBoundsInRoot()
        val newRecipe = composeRule.onNode(hasContentDescription("New recipe")).getUnclippedBoundsInRoot()
        val lastRecipe = composeRule.onNodeWithText("Linsensuppe").getUnclippedBoundsInRoot()
        // The title, not the area of the same name in the bar.
        val title = composeRule.onAllNodes(hasText("Recipes"), useUnmergedTree = true).fetchSemanticsNodes()
            .minBy { it.boundsInRoot.top }.boundsInRoot
        val filters = composeRule.onNodeWithText("Category").fetchSemanticsNode().boundsInRoot
        assertTrue("field ends at ${field.bottom}, bar starts at ${bar.top}", field.bottom <= bar.top)
        assertTrue(lastRecipe.bottom <= field.top)
        assertTrue("New recipe ends at ${newRecipe.bottom}, field at ${field.top}", newRecipe.bottom <= field.top)
        assertTrue(title.bottom <= filters.top)
    }

    @Test
    fun plannedAndCookedFirst() {
        start {
            val soup = recipe("Linsensuppe")
            val pancakes = recipe("Pfannkuchen")
            recipe("Dal")
            event(plan(), "linsen", "Linsensuppe", "2026-12-03T18:30", "2026-12-03T19:00") {
                setRecipe("rLinsensuppe", testCredentials.server.url)
            }
            cooked(soup, daysAgo = 30)
            cooked(soup, daysAgo = 33)
            cooked(pancakes, daysAgo = 7)
        }
        waitFor("Pfannkuchen")
        assertEquals(0, count(suggestionList))

        focusTheSearch()

        waitForSuggestions(listOf("Linsensuppe", "Pfannkuchen"))
        // Directly above the field.
        val list = composeRule.onNode(suggestionList).getUnclippedBoundsInRoot()
        assertTrue(list.bottom <= composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot().top)
    }

    @Test
    fun aRecipeOnlyPlannedIsSuggested() {
        start {
            recipe("Dal")
            recipe("Linsensuppe")
            event(plan(), "dal", "Dal", "2026-12-09T18:30", "2026-12-09T19:00") {
                setRecipe("rDal", testCredentials.server.url)
            }
        }
        waitFor("Linsensuppe")

        focusTheSearch()

        waitForSuggestions(listOf("Dal"))
    }

    @Test
    fun nothingLikelyYet() {
        start {
            recipe("Linsensuppe")
            recipe("Pfannkuchen")
        }
        waitFor("Pfannkuchen")

        focusTheSearch()

        assertEquals(0, count(suggestionList))
        assertEquals(1, count(hasText("Linsensuppe")))
        assertEquals(1, count(hasText("Pfannkuchen")))
    }

    @Test
    fun matchingAWord() {
        lateinit var app: TestApp
        var soup = 0L
        start {
            app = this
            soup = recipe("Rote Linsensuppe")
            recipe("Linzer Torte")
            recipe("Pfannkuchen")
        }
        waitFor("Pfannkuchen")
        focusTheSearch()

        composeRule.onNode(hasSetTextAction()).performTextInput("lin")

        waitForSuggestions(listOf("Linzer Torte", "Rote Linsensuppe"))
        app.cooked(soup, daysAgo = 1)
        waitForSuggestions(listOf("Rote Linsensuppe", "Linzer Torte"))
    }

    @Test
    fun openingFromASuggestion() {
        start {
            val soup = recipe("Linsensuppe")
            recipe("Pfannkuchen")
            cooked(soup, daysAgo = 2)
        }
        waitFor("Pfannkuchen")
        focusTheSearch()
        waitForSuggestions(listOf("Linsensuppe"))

        composeRule.onNode(hasText("Linsensuppe") and hasAnyAncestor(suggestionList)).performClick()

        // The recipe view, with the recipe's step.
        waitFor("Kochen.")
        assertEquals(0, count(suggestionList))
    }

    @Test
    fun symbolsOfComingFunctions() {
        start { recipe("Linsensuppe") }
        waitFor("Linsensuppe")
        assertEquals(1, count(hasContentDescription("Recipe from a link")))
        assertEquals(1, count(hasContentDescription("Recipe from a photo")))
        assertEquals(1, count(hasContentDescription("Voice input")))

        composeRule.onNode(hasContentDescription("Recipe from a photo")).performClick()

        waitFor("Recipe from a photo: coming soon")
        composeRule.onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    }

    @Test
    fun theSearchKeepsItsClearButton() {
        start { recipe("Linsensuppe") }
        waitFor("Linsensuppe")
        assertEquals(0, count(hasContentDescription("Clear search")))

        composeRule.onNode(hasSetTextAction()).performTextInput("lin")

        assertEquals(1, count(hasContentDescription("Clear search")))
        assertEquals(0, count(hasContentDescription("Voice input")))
    }

    @Test
    @Config(qualifiers = "en-w360dp-h800dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text metrics, to see whether the hint is cut.
    fun theHintFitsANarrowScreen() {
        start { recipe("Linsensuppe") }
        waitFor("Linsensuppe")

        val hint = composeRule.onAllNodes(hasText("Search recipes"), useUnmergedTree = true).fetchSemanticsNodes()
            .single { SemanticsActions.GetTextLayoutResult in it.config }
        val layouts = mutableListOf<TextLayoutResult>()
        hint.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)

        val layout = layouts.single()
        val room = layout.layoutInput.constraints.maxWidth
        assertEquals(1, layout.lineCount)
        assertFalse(layout.isLineEllipsized(0))
        assertTrue(
            "the hint needs ${layout.multiParagraph.intrinsics.maxIntrinsicWidth} px of $room",
            layout.multiParagraph.intrinsics.maxIntrinsicWidth <= room,
        )
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1_000L
        const val WAIT = 5_000L
    }
}
