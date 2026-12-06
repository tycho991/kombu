package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Task 1.1 of thumb-reach-layout: the short area bar (spec shopping-list, "Areas of the app", "A short bar"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class AreaBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    // Real text metrics: the default graphics mode measures the labels far too tall.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aShortBar() {
        composeRule.setContent {
            KombuTheme {
                // The spec counts the bar without the system navigation area below it.
                AreaBar(
                    selected = Area.SHOPPING,
                    onSelect = {},
                    modifier = Modifier.consumeWindowInsets(WindowInsets.systemBars),
                )
            }
        }

        val height = composeRule.onNodeWithTag(AREA_BAR_TAG).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("bar is $height high", height <= 64.dp)
        listOf("Recipes", "Plan", "Shopping", "Household").forEach {
            composeRule.onNode(hasText(it) and isSelectable()).assertIsDisplayed()
        }
        composeRule.onNode(hasText("Shopping") and isSelectable()).assertIsSelected()
        composeRule.onNode(hasText("Recipes") and isSelectable()).assertIsNotSelected()
    }
}
