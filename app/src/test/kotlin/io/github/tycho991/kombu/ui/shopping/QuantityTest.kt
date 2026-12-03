package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tasks 3.1 to 3.4 of shopping-quantities in English. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class QuantityTest : ShoppingTestBase() {
    @Test
    fun theQuantityIsShownAtTheEndOfTheRowInEnglish() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Butter", quantity = "2 package")
            item(list, "Hefe", quantity = "1 package")
            item(list, "Milch", quantity = "1.5 l")
            item(list, "Eier", quantity = "10")
        }

        waitFor("Butter")
        waitFor(shown("2 packages"))
        waitFor(shown("1 package"))
        waitFor(shown("1.5 l"))
        waitFor("10")
        // Name first, the quantities at the end in one column (spec "Name first", design D4 of shopping-list-layout).
        assertTrue(left(shown("2 packages")) > left("Butter"))
        assertEquals(left("Butter"), left("Hefe"))
        assertEquals(right(shown("2 packages")), right(shown("1 package")))
    }

    @Test
    fun aQuantityKombuCannotReadIsShownAsStored() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "2 cups")
        }

        waitFor("2 cups")
        composeRule.onNodeWithText("Mehl").assertExists()
    }

    // Robolectric's default graphics measure text at about a pixel per character; widths need the native ones.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongQuantityIsCutShortAndLeavesTheNameItsRoom() {
        val long = "2 packages of 500 g each, the organic one from the shelf at the back"
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Hafermilch", quantity = long)
        }
        waitFor(long)

        val quantity = composeRule.onNodeWithText(long, useUnmergedTree = true).getBoundsInRoot()
        val name = composeRule.onNodeWithText("Hafermilch", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("name ${name.right - name.left} wide", name.right - name.left >= 60.dp)
        assertTrue(name.right <= quantity.left)
    }

    private lateinit var list: LocalTaskList

    private fun open(name: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
        waitFor("Quantity")
    }

    private fun chip(text: String) = composeRule.onNode(hasText(text) and isSelectable())

    @Test
    fun twoPackagesAreChosenWithTwoTaps() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter")
        }

        open("Butter")
        chip("Package").performClick()
        chip(shown("2 packages")).performClick()
        composeRule.onNodeWithText("Done").performClick()

        waitFor(shown("2 packages"))
        assertEquals("2 package", items(list).single().quantity)
        waitForSyncCalls()
    }

    @Test
    fun aValueWithoutChipIsShownSelectedBesideTheTypicalOnes() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "300 g")
        }

        open("Mehl")

        chip("g").assertIsSelected()
        chip(shown("300 g")).assertIsSelected()
        chip(shown("250 g")).assertExists()
        val selected = composeRule.onAllNodes(isSelectable() and isSelected()).fetchSemanticsNodes()
        assertEquals(
            listOf("g", shown("300 g")),
            // The navigation bar's "Shopping" is selected as well.
            selected.map { node -> node.config[SemanticsProperties.Text].joinToString() } - "Shopping",
        )
    }

    @Test
    fun clearingRemovesTheQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", quantity = "2")
        }

        open("Milch")
        chip("None").performClick()
        composeRule.onNodeWithText("Done").performClick()

        waitUntilGone("2")
        assertNull(items(list).single().quantity)
    }

    @Test
    fun anUnknownStoredValueStaysWhenTheDetailsClose() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "2 cups")
        }

        open("Mehl")
        composeRule.onNodeWithText("Done").performClick()

        waitUntilGone("Done")
        waitFor("2 cups")
        // Nothing is stored and no sync is asked for, also a moment after the details closed.
        assertHoldsFor("no sync call and the value unchanged") {
            app.sync.calls.none { it == "afterLocalChange" } && items(list).single().quantity == "2 cups"
        }
    }

    private fun add(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
    }

    private fun stored() = items(list).associate { it.summary to it.quantity }

    @Test
    fun aQuantityTypedWithTheNameBecomesTheQuantity() {
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Add an item")

        add("500g Mehl")
        waitFor("Mehl")
        add("2 Äpfel")
        waitFor("Äpfel")

        assertEquals(mapOf("Mehl" to "500 g", "Äpfel" to "2"), stored())
        waitFor(shown("500 g"))
    }

    @Test
    fun textThatIsNotAQuantityStaysTheName() {
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Add an item")

        listOf("2-3 Zwiebeln", "ca. 200 g Käse", "4711 Echt Kölnisch Wasser").forEach { text ->
            add(text)
            waitFor(text)
        }

        assertEquals(
            mapOf("2-3 Zwiebeln" to null, "ca. 200 g Käse" to null, "4711 Echt Kölnisch Wasser" to null),
            stored(),
        )
    }

    @Test
    fun aQuantityIsAddedToTheItemAlreadyOnTheList() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }
        waitFor("Mehl")

        add("1 kg Mehl")
        waitFor("Mehl is already on the list")
        composeRule.onNodeWithText("Add " + shown("1 kg")).performClick()

        waitFor(shown("1.5 kg"))
        assertEquals(mapOf("Mehl" to "1.5 kg"), stored())
        waitForSyncCalls()
    }

    @Test
    fun addingTheSameNameAgainOffersOneMore() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }
        waitFor("Milch")

        add("milch")
        waitFor("Milch is already on the list")
        composeRule.onNodeWithText("Add 1").performClick()

        waitFor("2")
        assertEquals(mapOf("Milch" to "2"), stored())
    }

    @Test
    fun quantitiesThatDoNotAddUpAreOnlyPointedOut() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter", quantity = "1 package")
        }
        waitFor("Butter")

        add("250 g Butter")

        waitFor("Butter is already on the list")
        assertEquals(0, count(hasText("Add 250", substring = true)))
        assertEquals(mapOf("Butter" to "1 package"), stored())
    }

    @Test
    fun theConflictViewShowsBothQuantities() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") {
                copy(
                    local = ics("milch", "Milch", quantity = "2"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = ics("milch", "Milch", quantity = "3"),
                    serverEtag = "\"2\"",
                )
            }
        }

        waitFor("Changed on two devices – tap to decide")
        composeRule.onNodeWithText("Milch").performClick()

        waitFor("This device")
        waitFor("2")
        waitFor("3")
        composeRule.onNodeWithText("Take the server's").performClick()
        waitUntilGone("Changed on two devices – tap to decide")
        assertEquals(mapOf("Milch" to "3"), stored())
    }

    @Test
    fun aConflictSideWithoutQuantitySaysSo() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") {
                copy(
                    local = ics("milch", "Vollmilch", quantity = "2"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = ics("milch", "Hafermilch"),
                    serverEtag = "\"2\"",
                )
            }
        }

        waitFor("Vollmilch")
        composeRule.onNodeWithText("Vollmilch").performClick()

        waitFor("No quantity")
        waitFor("Hafermilch")
    }
}
