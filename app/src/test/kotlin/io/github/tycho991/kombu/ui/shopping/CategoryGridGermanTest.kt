package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 6.4 of item-details-redesign: the category grid in two rows that scroll sideways, in German. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class CategoryGridGermanTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList

    private fun open(name: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
        waitFor("Kategorie")
    }

    /** The symbol or button [name] in the grid, not the badge of a row behind the sheet. */
    private fun cell(name: String) =
        composeRule.onNode(hasContentDescription(name) and hasAnyAncestor(hasTestTag(CATEGORY_GRID_TAG)))

    @Test
    fun twoRowsFilledColumnByColumnThatScroll() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Schrauben", "Baumarkt")
            item(list, "Futter", "Tierbedarf")
            item(list, "Batterien")
        }

        open("Batterien")

        val produce = cell("Obst & Gemüse").getBoundsInRoot()
        val bakery = cell("Brot & Backwaren").getBoundsInRoot()
        val meat = cell("Fleisch & Fisch").getBoundsInRoot()
        assertEquals("first column", produce.left, bakery.left)
        assertTrue("bakery below produce", bakery.top >= produce.bottom)
        assertTrue("meat in the next column, first row", meat.left > produce.right && meat.top == produce.top)

        // Every visible cell sits in one of the two rows; cells out of view have empty bounds.
        val tops = listOf("Kühlregal", "Getränke", "Haushalt", "Baumarkt")
            .map { cell(it).getBoundsInRoot().top }
        assertTrue("two rows: $tops", tops.all { it == produce.top || it == bakery.top })

        // The last visible column is cut at the edge, and swiping shows the rest.
        val grid = composeRule.onNodeWithTag(CATEGORY_GRID_TAG).getBoundsInRoot()
        cell("Kategorien verwalten").assertIsNotDisplayed()
        // Bounds are clipped at the edge, so the columns are placed by their step instead.
        val step = meat.left - produce.left
        val width = produce.right - produce.left
        val cut = (0 until 9).map { produce.left + step * it }.any { it < grid.right && it + width > grid.right }
        assertTrue("a column is cut at the right edge", cut)

        composeRule.onNodeWithTag(CATEGORY_GRID_TAG).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        cell("Kategorien verwalten").assertIsDisplayed()
    }

    @Test
    fun theGridOpensAtTheChosenCategory() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Schrauben", "Baumarkt")
        }

        open("Schrauben")

        cell("Baumarkt").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun theGapKeepsHalfAColumnInView() {
        // 15 columns of 48 dp do not fit into 363 dp: six whole columns, then half of the seventh.
        val gap = columnGap(363.dp, 15)
        assertEquals(363f, 6 * (48f + gap.value) + 24f, 0.01f)
        // Columns that fit keep the usual gap.
        assertEquals(12.dp, columnGap(363.dp, 3))
        // A narrow width never squeezes the gap below 8 dp.
        assertEquals(8.dp, columnGap(60.dp, 15))
    }
}
