package io.github.tycho991.kombu.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import io.github.tycho991.kombu.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 1.2 of unified-input-bar: the shared bottom bar with its symbols of coming functions (spec input-bar "Symbols
 * of coming functions" and "Notice for a function that is not built yet").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class BottomInputBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var text by mutableStateOf("")
    private val coming = mutableListOf<ComingFunction>()
    private var cleared = 0
    private var linkTaps = 0

    private fun show(suggestions: List<String> = emptyList()) = composeRule.setContent {
        BottomInputBar(
            text = text,
            onText = { text = it },
            field = InputField(
                hint = "Search recipes",
                leading = R.drawable.ic_search,
                textAction = TextAction(R.drawable.ic_close, "Clear search") { cleared++ },
                coming = listOf(ComingFunction.RECIPE_PHOTO, ComingFunction.VOICE),
                actions = listOf(FieldAction(R.drawable.ic_link, "Recipe from a link") { linkTaps++ }),
            ),
            suggestions = InputSuggestions(
                rows = suggestions,
                label = "Suggested recipes",
                key = { it },
                name = { it },
                leading = {},
                onChoose = {},
            ),
            onComing = { coming += it },
        )
    }

    private fun count(description: String) =
        composeRule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size

    @Test
    fun symbolsWhileEmptyNamedByTheirFunction() {
        show()

        assertEquals(1, count("Recipe from a link"))
        assertEquals(1, count("Recipe from a photo"))
        assertEquals(1, count("Voice input"))
        assertEquals(0, count("Clear search"))
        composeRule.onNode(hasText("Search recipes")).assertExists()
    }

    @Test
    fun typingMakesRoom() {
        show()

        composeRule.onNode(hasSetTextAction()).performTextInput("lin")

        assertEquals(0, count("Recipe from a link"))
        assertEquals(0, count("Recipe from a photo"))
        assertEquals(0, count("Voice input"))
        composeRule.onNodeWithContentDescription("Clear search").performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun spacesAreText() {
        show()

        composeRule.onNode(hasSetTextAction()).performTextInput("  ")

        assertEquals(1, count("Clear search"))
        assertEquals(0, count("Voice input"))
    }

    @Test
    fun aComingFunctionLeavesTheTextAsItIs() {
        show()

        composeRule.onNodeWithContentDescription("Recipe from a photo").performClick()
        composeRule.onNodeWithContentDescription("Voice input").performClick()

        assertEquals(listOf(ComingFunction.RECIPE_PHOTO, ComingFunction.VOICE), coming)
        assertEquals("", text)
    }

    @Test
    fun anActionRunsAndFocusesTheField() {
        show()

        composeRule.onNodeWithContentDescription("Recipe from a link").performClick()

        assertEquals(1, linkTaps)
        assertEquals(emptyList<ComingFunction>(), coming)
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun suggestionsOnlyWhileFocused() {
        show(suggestions = listOf("Linsensuppe"))
        composeRule.onAllNodes(hasContentDescription("Suggested recipes")).assertCountEquals(0)

        composeRule.onNode(hasSetTextAction()).requestFocus()

        composeRule.onAllNodes(hasContentDescription("Suggested recipes")).assertCountEquals(1)
        composeRule.onNode(hasText("Linsensuppe")).assertExists()
    }
}
