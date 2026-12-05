package io.github.tycho991.kombu.ui.recipes.list

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Tasks 4.1 and 4.2 of recipe-from-link: the offer of a link in the recipe search and the link symbol (specs
 * recipe-browsing "Link in the search field" and input-bar "Link symbol"). The links are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class RecipeLinkSearchTest : PlanTestBase() {
    private val link = "https://example.org/rezepte/linsensuppe"
    private val suggestionList = hasContentDescription("Suggested recipes")
    private val offer = hasText("Get recipe from this link") and hasAnyAncestor(suggestionList)

    private fun start(prepare: TestApp.() -> Unit = { recipe("Linsensuppe") }) {
        start(Area.RECIPES, prepare)
        waitFor(hasText("Search recipes"))
    }

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun waitFor(matcher: SemanticsMatcher) = composeRule.waitUntil(WAIT) { count(matcher) > 0 }

    private fun field() = composeRule.onNode(hasSetTextAction())

    private fun fieldHolds(text: String) =
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))

    private fun clipboard(text: String?) {
        val manager = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
        if (text == null) manager.clearPrimaryClip() else manager.setPrimaryClip(ClipData.newPlainText("", text))
    }

    // 4.1: the offer in the search field

    @Test
    fun aPastedLinkOffersItsRecipeInsteadOfTheSuggestions() {
        start()
        field().requestFocus()

        field().performTextInput(link)

        waitFor(offer)
        assertEquals(1, count(hasContentDescription("Get the recipe from example.org")))
        assertEquals(0, count(hasText("Linsensuppe") and hasAnyAncestor(suggestionList)))
    }

    @Test
    fun tappingTheOfferEmptiesTheFieldAndStartsTheImport() {
        start()
        field().requestFocus()
        field().performTextInput(link)
        waitFor(offer)

        composeRule.onNode(offer).performClick()

        waitFor(hasText("Kombu found no recipe on this page."))
        assertEquals(listOf(link), app.links.loaded)
        composeRule.onNode(hasText("Cancel")).performClick()
        waitFor(hasText("Search recipes"))
        fieldHolds("")
    }

    @Test
    fun aLinkWithMoreTextIsASearch() {
        start()
        field().requestFocus()

        field().performTextInput("Linsensuppe $link")

        composeRule.waitForIdle()
        assertEquals(0, count(offer))
    }

    // 4.2: the link symbol

    @Test
    fun theLinkSymbolPutsALinkFromTheClipboardIntoTheField() {
        start()
        clipboard(link)

        composeRule.onNode(hasContentDescription("Recipe from a link")).performClick()

        waitFor(offer)
        fieldHolds(link)
        field().assertIsFocused()
    }

    @Test
    fun withoutALinkTheSymbolFocusesTheFieldAndGivesAHint() {
        start()
        clipboard("Linsensuppe mit Zitrone")

        composeRule.onNode(hasContentDescription("Recipe from a link")).performClick()

        waitFor(hasText("Paste a recipe link to get the recipe"))
        fieldHolds("")
        field().assertIsFocused()
        assertEquals(0, count(hasText("coming soon", substring = true)))
    }

    @Test
    fun anEmptyClipboardAlsoGivesTheHint() {
        start()
        clipboard(null)

        composeRule.onNode(hasContentDescription("Recipe from a link")).performClick()

        waitFor(hasText("Paste a recipe link to get the recipe"))
        fieldHolds("")
    }

    private companion object {
        const val WAIT = 5_000L
    }
}
