package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tasks 3.1 to 3.4 of shopping-quantities, tasks 3.2 and 4.3 of item-details-redesign and tasks 4.3 and 4.4 of
 * smarter-quantities in English.
 */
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

    /** A unit chip after tapping the center of the wheel. */
    private fun unit(text: String) = composeRule.onNode(hasText(text) and isSelectable())

    private fun slide(position: Int) = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG)
        .performSemanticsAction(SemanticsActions.SetProgress) { it(position.toFloat()) }

    private fun openEntry() = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).performClick()

    private fun assertUnchangedAfterClosing(quantity: String) = assertHoldsFor("no sync call and the value unchanged") {
        app.sync.calls.none { it == "afterLocalChange" } && items(list).single().quantity == quantity
    }

    @Test
    fun twoPackagesAreChosenWithTheUnitAndTheWheel() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter")
        }

        open("Butter")
        openEntry()
        unit("Packages").performClick()
        slide(2)
        waitFor(shown("2 packages"))
        closeDetails()

        waitUntilRead("2 packages stored", { items(list).single() }) { it.quantity == "2 package" }
        waitFor(shown("2 packages"))
        waitForSyncCalls()
    }

    @Test
    fun theUnitChipShowsTheUnitSpelledOut() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", quantity = "1.5 l")
        }

        open("Milch")

        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Litres")
    }

    @Test
    fun aValueWithoutStepStaysWhenTheDetailsClose() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Saft", quantity = "0.4 l")
        }

        open("Saft")
        // The heading shows it, besides the row behind the sheet.
        waitUntil("0.4 l in the heading") { count(hasText(shown("0.4 l"))) >= 2 }
        closeDetails()

        assertUnchangedAfterClosing("0.4 l")
    }

    @Test
    fun clearingRemovesTheQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", quantity = "2")
        }

        open("Milch")
        slide(0)
        waitFor("No quantity")
        closeDetails()

        waitUntilRead("quantity cleared", { items(list).single() }) { it.quantity == null }
    }

    @Test
    fun anUnknownStoredValueStaysWhenTheDetailsClose() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "2 cups")
        }

        open("Mehl")
        waitUntil("2 cups in the heading") { count(hasText("2 cups")) >= 2 }
        closeDetails()

        waitFor("2 cups")
        // Nothing is stored and no sync is asked for, also a moment after the details closed.
        assertUnchangedAfterClosing("2 cups")
    }

    @Test
    fun aTypedQuantitySetsTheQuantityAndItsUnit() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Quittensaft")
        }

        open("Quittensaft")
        openEntry()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).performTextInput("0.7 l")
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Litres")
        closeDetails()

        waitUntilRead("0.7 l stored", { items(list).single() }) { it.quantity == "0.7 l" }
    }

    @Test
    fun typedTextThatIsNotAQuantityIsMarkedAndChangesNothing() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }

        open("Mehl")
        openEntry()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).performTextInput("about two")
        waitFor("Kombu cannot read this quantity.")
        closeDetails()

        assertUnchangedAfterClosing("500 g")
    }

    @Test
    fun anotherUnitKeepsTheNumberOnlyWhenItIsAStep() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter", quantity = "2")
            item(list, "Saft", quantity = "1.5 l")
        }

        open("Butter")
        openEntry()
        unit("Packages").performClick()
        waitFor(shown("2 packages"))
        closeDetails()
        waitUntilRead("2 packages stored", { items(list).single { it.summary == "Butter" } }) {
            it.quantity == "2 package"
        }

        open("Saft")
        openEntry()
        unit("Grams").performClick()
        waitFor("No quantity")
        closeDetails()
        waitUntilRead("quantity cleared", { items(list).single { it.summary == "Saft" } }) { it.quantity == null }
    }

    @Test
    fun theUnitIsLearnedFromAnItemOfTheSameName() {
        start {
            list = chosen("einkauf", "Einkauf")
            bought(list, "Milch", at = app.now - 60_000, quantity = "1 l")
            item(list, "Hafermilch")
            item(list, "milch", category = null) { copy(href = "${list.href}milch-2.ics") }
        }

        open("milch")
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Litres")
        waitFor("No quantity")
        closeDetails()

        open("Hafermilch")
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Pieces")
    }

    // Typing in the wheel's unit, converting and the suggestion (tasks 4.3 and 4.4 of smarter-quantities)

    private fun wheel() = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG)

    private fun wheelDescription(): String? = wheel().fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.StateDescription)?.replace('\u00A0', ' ')

    private fun wheelPosition(): Int =
        checkNotNull(wheel().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
            .current.toInt()

    /** `Milch` ticked off with 1 l a minute ago, and a new `milch` without quantity in the list. */
    private fun milkBoughtBefore() = start {
        list = chosen("einkauf", "Einkauf")
        bought(list, "Milch", at = app.now - 60_000, quantity = "1 l")
        item(list, "milch", category = null) { copy(href = "${list.href}milch-2.ics") }
    }

    private fun milch() = items(list).single { it.summary == "milch" }

    @Test
    fun aNumberAloneTakesTheWheelsUnit() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }

        open("Mehl")
        openEntry()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).performTextInput("750")
        waitFor(shown("750 g"))
        closeDetails()

        waitUntilRead("750 g stored", { items(list).single() }) { it.quantity == "750 g" }
    }

    @Test
    fun gramsBecomeKilograms() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }

        open("Mehl")
        openEntry()
        unit("Kilograms").performClick()
        waitFor(shown("0.5 kg"))
        closeDetails()

        waitUntilRead("0.5 kg stored", { items(list).single() }) { it.quantity == "0.5 kg" }
    }

    @Test
    fun theWheelRestsAtTheSuggestionAndATapTakesIt() {
        milkBoughtBefore()

        open("milch")
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Litres")
        waitFor("No quantity")
        assertEquals("No quantity, suggested: 1 l", wheelDescription())
        assertEquals(7, wheelPosition())

        // The first tap takes the suggestion, the next one opens the units.
        openEntry()
        waitUntil("1 l chosen") { wheelDescription() == "1 l" }
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertDoesNotExist()
        openEntry()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertExists()
        closeDetails()

        waitUntilRead("1 l stored", { milch() }) { it.quantity == "1 l" }
    }

    @Test
    fun closingWithoutChoosingStoresNoQuantity() {
        milkBoughtBefore()

        open("milch")
        waitUntil("the suggestion") { wheelDescription() == "No quantity, suggested: 1 l" }
        closeDetails()

        assertHoldsFor("no sync call and no quantity") {
            app.sync.calls.none { it == "afterLocalChange" } && milch().quantity == null
        }
    }

    @Test
    fun turningFromTheSuggestionChoosesWhereTheWheelRests() {
        milkBoughtBefore()

        open("milch")
        slide(8)
        waitFor(shown("1.5 l"))
        closeDetails()
        waitUntilRead("1.5 l stored", { milch() }) { it.quantity == "1.5 l" }
    }

    @Test
    fun turningToTheFirstPositionLeavesNoSuggestion() {
        start {
            list = chosen("einkauf", "Einkauf")
            bought(list, "Mehl", at = app.now - 60_000, quantity = "500 g")
            item(list, "mehl", category = null) { copy(href = "${list.href}mehl-2.ics") }
        }

        open("mehl")
        waitUntil("the suggestion") { wheelPosition() > 0 }
        slide(0)
        waitUntil("no suggestion") { wheelDescription() == "No quantity, unit Grams" }
        assertEquals(0, wheelPosition())
        // Without a suggestion, the first tap opens the units.
        openEntry()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertExists()
        assertEquals("No quantity, unit Grams", wheelDescription())
    }

    @Test
    fun aTakenSuggestionConvertsToKilograms() {
        start {
            list = chosen("einkauf", "Einkauf")
            bought(list, "Mehl", at = app.now - 60_000, quantity = "500 g")
            item(list, "mehl", category = null) { copy(href = "${list.href}mehl-2.ics") }
        }

        open("mehl")
        waitUntil("the suggestion") { wheelDescription() == "No quantity, suggested: 500 g" }
        openEntry()
        waitUntil("500 g chosen") { wheelDescription() == "500 g" }
        openEntry()
        unit("Kilograms").performClick()
        waitUntil("0.5 kg chosen") { wheelDescription() == "0.5 kg" }
        closeDetails()

        waitUntilRead("0.5 kg stored", { items(list).single { it.summary == "mehl" } }) { it.quantity == "0.5 kg" }
    }

    @Test
    fun milkAddedAgainRestsAtItsUsualQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            bought(list, "Milch", at = app.now - 60_000, quantity = "1 l")
        }
        waitFor("Add an item")

        add("milch")
        waitUntilRead("Milch open again", { items(list).single() }) { !it.completed && it.quantity == null }
        // The done row leaves as the open one comes.
        waitUntil("one row of Milch") { count(hasText("Milch")) == 1 }
        open("Milch")

        waitUntil("the suggestion") { wheelDescription() == "No quantity, suggested: 1 l" }
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Litres")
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
