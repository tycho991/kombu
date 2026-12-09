package io.github.tycho991.kombu.ui

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Task 4.1 of unified-input-bar and task 6.3 of household-chores: the bottom field looks the same in the recipe
 * list, the plan, the shopping list and the household area, each with its own hint and symbols (spec input-bar "Same
 * input bar in every area" and "Symbols of coming functions").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real drawing, to compare the fields' colors.
class InputBarLookTest : PlanTestBase() {
    /**
     * Where the field of an area sits, how far above the area bar, and its colors: [fill] inside, near its top edge
     * in the middle, and [corner] at its top left corner, which a fully rounded field leaves to the screen.
     */
    private data class Look(
        val left: Float,
        val right: Float,
        val height: Float,
        val gapToBar: Float,
        val fill: Int,
        val corner: Int,
    )

    private fun count(text: String) = composeRule.onAllNodes(hasContentDescription(text)).fetchSemanticsNodes().size

    /** Opens [area] from the area bar and measures its field, which shows [hint]. */
    private fun open(area: String, hint: String): Look {
        composeRule.onNode(hasText(area) and isSelectable()).performClick()
        composeRule.waitUntil(WAIT) {
            composeRule.onAllNodes(hasSetTextAction() and hasText(hint)).fetchSemanticsNodes().isNotEmpty()
        }
        val field: DpRect = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().let { node ->
            with(composeRule.density) {
                val bounds = node.boundsInRoot
                DpRect(bounds.left.toDp(), bounds.top.toDp(), bounds.right.toDp(), bounds.bottom.toDp())
            }
        }
        val bar = composeRule.onNodeWithTag(AREA_BAR_TAG).fetchSemanticsNode().boundsInRoot
        val barTop = with(composeRule.density) { bar.top.toDp() }
        val image = composeRule.onNode(hasSetTextAction()).captureToImage().asAndroidBitmap()
        return Look(
            left = field.left.value,
            right = field.right.value,
            height = (field.bottom - field.top).value,
            gapToBar = (barTop - field.bottom).value,
            fill = image.getPixel(image.width / 2, EDGE),
            corner = image.getPixel(1, 1),
        )
    }

    @Test
    fun sameLookInAllAreas() {
        start(Area.RECIPES) {
            plan()
            recipe("Linsensuppe")
            runBlocking { taskLists.choose(lists.add("einkauf", "Einkauf", true)) }
            runBlocking { choreLists.choose(lists.add("haushalt", "Haushalt", true)) }
        }

        val recipes = open("Recipes", "Search recipes")
        assertEquals(1, count("Recipe from a link"))
        assertEquals(1, count("Recipe from a photo"))
        assertEquals(1, count("Voice input"))

        val plan = open("Plan", "Plan a recipe")
        assertEquals(0, count("Recipe from a link"))
        assertEquals(0, count("Recipe from a photo"))
        assertEquals(1, count("Voice input"))

        val shopping = open("Shopping", "Add an item")
        assertEquals(0, count("Recipe from a link"))
        assertEquals(0, count("Recipe from a photo"))
        assertEquals(1, count("Voice input"))

        val household = open("Household", "Add a chore")
        assertEquals(0, count("Recipe from a link"))
        assertEquals(0, count("Recipe from a photo"))
        assertEquals(1, count("Voice input"))

        assertEquals(recipes, plan)
        assertEquals(recipes, shopping)
        assertEquals(recipes, household)
        // 16 dp to the sides and 8 dp above the area bar, in all four.
        assertEquals(16f, recipes.left, 0.5f)
        assertEquals(411f - 16f, recipes.right, 0.5f)
        assertEquals(8f, recipes.gapToBar, 0.5f)
        assertTrue("field height ${recipes.height}", recipes.height >= 48f)
        // Filled, not outlined: the fill reaches the top edge; fully rounded: the corner shows the screen.
        assertTrue(
            "fill ${recipes.fill.toUInt().toString(16)}, corner ${recipes.corner.toUInt().toString(16)}",
            recipes.fill != recipes.corner,
        )
    }

    private companion object {
        const val WAIT = 5_000L

        /** A few pixels below the field's top edge, above its text. */
        const val EDGE = 4
    }
}
