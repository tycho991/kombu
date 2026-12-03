package io.github.tycho991.kombu.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.tycho991.kombu.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Short facts in one line are joined by the separators of the string resources, spaces included. */
@RunWith(RobolectricTestRunner::class)
class JoinedTextTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun shows(expected: String, separator: Int = R.string.list_separator) {
        composeRule.setContent { Text(joined(listOf("Kühlregal", "vegan", "Curry"), separator)) }
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun theMiddleDotJoinsShortFactsInEnglish() = shows("Kühlregal · vegan · Curry")

    @Test
    @Config(qualifiers = "de")
    fun theMiddleDotJoinsShortFactsInGerman() = shows("Kühlregal · vegan · Curry")

    @Test
    @Config(qualifiers = "de")
    fun theCommaJoinsWithinASentence() = shows("Kühlregal, vegan, Curry", R.string.list_separator_comma)
}
