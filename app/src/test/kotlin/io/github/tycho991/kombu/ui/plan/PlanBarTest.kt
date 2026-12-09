package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.ui.AREA_BAR_TAG
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.testCredentials
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 3.3 of unified-input-bar: the plan's bottom field that plans a recipe (specs meal-plan "Recipe field at the
 * bottom of the plan" and "Planning a suggestion", input-bar "Notice for a function that is not built yet"). The
 * device stands on Wednesday 2026-12-02 in Berlin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanBarTest : PlanTestBase() {
    private val suggestionList = hasContentDescription("Suggested recipes")
    private val field = hasSetTextAction() and hasText("Plan a recipe")

    private fun TestApp.cooked(localId: Long, daysAgo: Long) = runBlocking {
        recipes.recordCooking(localId, now - daysAgo * DAY)
    }

    /** The texts of the suggested recipes, from top to bottom. */
    private fun suggestions(): List<String> = composeRule
        .onAllNodes(hasClickAction() and hasAnyAncestor(suggestionList))
        .fetchSemanticsNodes()
        .sortedBy { it.positionInRoot.y }
        .map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty() }

    private fun waitForSuggestions(wanted: List<String>) = composeRule.waitUntil(WAIT) { suggestions() == wanted }

    private fun count(matcher: SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher).fetchSemanticsNodes().size
    }

    private fun waitForField() = composeRule.waitUntil(WAIT) { count(field) == 1 }

    private fun focusTheField() {
        waitForField()
        composeRule.onNode(field).requestFocus()
        composeRule.waitForIdle()
    }

    private fun assertFieldEmpty() = composeRule.onNode(hasSetTextAction())
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))

    @Test
    fun fieldAtTheBottomOfThePlan() {
        start { plan() }
        waitForField()

        val bounds = composeRule.onNode(field).getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithTag(AREA_BAR_TAG).getUnclippedBoundsInRoot()
        val week = composeRule.onNode(hasScrollToNodeAction()).getUnclippedBoundsInRoot()
        assertTrue("field ends at ${bounds.bottom}, bar starts at ${bar.top}", bounds.bottom <= bar.top)
        assertTrue("week ends at ${week.bottom}, field starts at ${bounds.top}", week.bottom <= bounds.top)
        assertEquals(1, count(hasContentDescription("Voice input")))
    }

    @Test
    fun likelyRecipes() {
        start {
            recipe("Linsensuppe")
            val pancakes = recipe("Pfannkuchen")
            recipe("Dal")
            event(plan(), "linsen", "Linsensuppe", "2026-12-03T18:30", "2026-12-03T19:00") {
                setRecipe("rLinsensuppe", testCredentials.server.url)
            }
            cooked(pancakes, daysAgo = 7)
        }
        waitForField()
        assertEquals(0, count(suggestionList))

        focusTheField()

        waitForSuggestions(listOf("Linsensuppe", "Pfannkuchen"))
        val list = composeRule.onNode(suggestionList).getUnclippedBoundsInRoot()
        assertTrue(list.bottom <= composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot().top)
    }

    @Test
    fun matchingRecipes() {
        start {
            plan()
            recipe("Rote Linsensuppe")
            recipe("Linzer Torte")
            recipe("Pfannkuchen")
        }
        focusTheField()

        composeRule.onNode(hasSetTextAction()).performTextInput("lin")

        waitForSuggestions(listOf("Linzer Torte", "Rote Linsensuppe"))
    }

    @Test
    fun planningASuggestion() {
        start {
            plan()
            val pancakes = recipe("Pfannkuchen", servings = 4)
            cooked(pancakes, daysAgo = 2)
        }
        focusTheField()
        composeRule.onNode(hasSetTextAction()).performTextInput("pfann")
        waitForSuggestions(listOf("Pfannkuchen"))

        composeRule.onNode(hasText("Pfannkuchen") and hasAnyAncestor(suggestionList)).performClick()

        waitFor("Plan Pfannkuchen")
        assertTrue(shown("For 4 servings"))
        composeRule.onNode(hasText("December 6", substring = true) and hasClickAction()).performClick()
        composeRule.onNode(hasText("Breakfast") and isSelectable()).performClick()
        composeRule.onNode(hasText("Plan") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        waitFor("Pfannkuchen planned: Breakfast on Sunday, December 6")
        val event = VEvent.parse(meals().single().shown!!)!!
        assertEquals(4, event.servings)
        assertEquals("rPfannkuchen", event.recipe(testCredentials.server.url))
        assertFieldEmpty()
        assertEquals(0, count(suggestionList))
        waitForSync()
    }

    @Test
    fun showingThePlannedWeek() {
        start {
            plan()
            val pancakes = recipe("Pfannkuchen", servings = 2)
            cooked(pancakes, daysAgo = 2)
        }
        focusTheField()
        waitForSuggestions(listOf("Pfannkuchen"))
        composeRule.onNode(hasText("Pfannkuchen") and hasAnyAncestor(suggestionList)).performClick()
        waitFor("Plan Pfannkuchen")
        composeRule.onNode(hasText("December 16", substring = true) and hasClickAction()).performClick()
        composeRule.onNode(hasText("Plan") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        waitFor("Pfannkuchen planned: Dinner on Wednesday, December 16")
        waitForSync()
        assertFalse(shown("Wednesday, December 16"))
        // A notice of a coming function does not take the offer to show away (review of unified-input-bar).
        composeRule.onNode(hasContentDescription("Voice input")).performClick()
        assertTrue(shown("Show"))

        click("Show")

        waitFor("Wednesday, December 16")
        assertEquals(1, count(hasText("Pfannkuchen") and inSlot("Dinner on Wednesday, December 16")))
    }

    @Test
    fun cancellingKeepsTheText() {
        start {
            plan()
            recipe("Pfannkuchen", servings = 2)
        }
        focusTheField()
        composeRule.onNode(hasSetTextAction()).performTextInput("pfann")
        waitForSuggestions(listOf("Pfannkuchen"))
        composeRule.onNode(hasText("Pfannkuchen") and hasAnyAncestor(suggestionList)).performClick()
        waitFor("Plan Pfannkuchen")

        click("Cancel")

        waitForGone("Plan Pfannkuchen")
        composeRule.onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("pfann")))
        assertEquals(emptyList<Any>(), meals())
    }

    @Test
    fun readOnlyPlan() {
        start {
            plan(writable = false)
            recipe("Pfannkuchen")
        }
        waitFor("Thursday, December 3")

        assertEquals(0, count(hasText("Plan a recipe")))
        assertEquals(0, count(hasContentDescription("Voice input")))
    }

    @Test
    fun tappingTheMicrophone() {
        start { plan() }
        waitForField()

        composeRule.onNode(hasContentDescription("Voice input")).performClick()

        waitFor("Voice input: coming soon")
        assertFieldEmpty()
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1_000L
        const val WAIT = 5_000L
    }
}
