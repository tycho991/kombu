package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.ui.brand.KELP_MOTIF_TAG
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The moving motif above an empty shopping list (spec app-icon, "Where the motif moves"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class EmptyListMotifTest : ShoppingTestBase() {
    private val motif = hasTestTag(KELP_MOTIF_TAG)

    private fun motifs() = composeRule.onAllNodes(motif, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun anEmptyListShowsTheMotifUntilTheFirstItemIsAdded() {
        start { chosen("einkauf", "Einkauf") }
        waitFor("Nothing on the list", substring = true)

        assertEquals(1, motifs())

        composeRule.onNode(hasSetTextAction()).performTextInput("Milch")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        waitFor("Milch")

        assertEquals(0, motifs())
    }

    @Test
    fun anEmptyReadOnlyListHasNoMotif() {
        start { chosen("geteilt", "Geteilt", writable = false) }
        waitFor("Nothing on the list.")

        assertEquals(0, motifs())
    }

    @Test
    fun aListWithItemsHasNoMotif() {
        start { item(chosen("einkauf", "Einkauf"), "Brot") }
        waitFor("Brot")

        assertEquals(0, motifs())
    }
}
