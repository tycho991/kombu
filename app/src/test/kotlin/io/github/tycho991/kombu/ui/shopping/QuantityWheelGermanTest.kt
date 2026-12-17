package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 6.3 of item-details-redesign and task 4.3 of smarter-quantities: the quantity wheel in the item details, in
 * German.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class QuantityWheelGermanTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList

    private fun open(name: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
        waitFor("Menge")
    }

    private fun wheel() = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG)

    private fun turnTo(position: Int) =
        wheel().performSemanticsAction(SemanticsActions.SetProgress) { it(position.toFloat()) }

    private fun wheelState(): Pair<Int, Int> {
        val info = checkNotNull(wheel().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
        return info.current.toInt() to info.range.endInclusive.toInt()
    }

    private fun stateDescription(): String? =
        wheel().fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun theSuggestionInGerman() {
        start {
            list = chosen("einkauf", "Einkauf")
            bought(list, "Saft", at = app.now - 60_000, quantity = "0.7 l")
            item(list, "saft", category = null) { copy(href = "${list.href}saft-2.ics") }
        }

        open("saft")
        waitUntil("the suggestion") { stateDescription()?.replace('\u00A0', ' ') == "Keine Menge, Vorschlag: 0,7 l" }
        wheel().performClick()
        waitUntil("0,7 l chosen") { stateDescription()?.replace('\u00A0', ' ') == "0,7 l" }
        closeDetails()

        waitUntilRead("0.7 l stored", { items(list).single { it.summary == "saft" } }) { it.quantity == "0.7 l" }
    }

    @Test
    fun twoPackages() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter", quantity = "1 package")
        }

        open("Butter")
        turnTo(2)
        // The row behind the sheet still shows 1 Packung, so this is the heading.
        waitFor(shown("2 Packungen"))
        closeDetails()

        waitUntilRead("2 packages stored", { items(list).single() }) { it.quantity == "2 package" }
    }

    @Test
    fun tappingANumberChoosesIt() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Eier", quantity = "9")
        }

        open("Eier")
        composeRule.onNodeWithTag(wheelCellTag(10)).performClick()
        waitUntil("10 chosen") { wheelState().first == 10 }
        closeDetails()

        waitUntilRead("10 stored", { items(list).single() }) { it.quantity == "10" }
    }

    @Test
    fun aValueWithoutStepHasItsOwnPositionAndStays() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Saft", quantity = "0.4 l")
        }

        open("Saft")
        // 0.4 l sits between 0.33 l and 0.5 l, one position more than the steps of litres.
        assertEquals(4 to ShoppingQuantity.steps(ShoppingUnit.LITER).size + 1, wheelState())
        assertEquals(shown("0,4 l"), stateDescription())
        turnTo(5)
        waitUntil("0,5 l chosen") { stateDescription() == shown("0,5 l") }
        turnTo(4)
        waitUntil("0,4 l chosen again") { stateDescription() == shown("0,4 l") }
        closeDetails()

        waitUntilRead("0.4 l kept", { items(list).single() }) { it.quantity == "0.4 l" }
    }

    @Test
    fun aValueBeyondTheLastStepComesAfterIt() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Servietten", quantity = "200")
        }

        open("Servietten")

        val (position, last) = wheelState()
        assertEquals(ShoppingQuantity.steps(null).size + 1, last)
        assertEquals(last, position)
    }

    @Test
    fun aShorterUnitWithoutTheNumberClearsTheQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Servietten", quantity = "100")
        }

        open("Servietten")
        wheel().performClick()
        composeRule.onNode(hasText("Bund") and isSelectable()).performClick()
        waitFor("Keine Menge")
        // The wheel of bunches is shorter; it must not take the clamped position as a turn.
        assertHoldsFor(
            "still no quantity",
        ) { stateDescription() == "Keine Menge, Einheit Bund" && wheelState().first == 0 }
        closeDetails()

        waitUntilRead("quantity cleared", { items(list).single() }) { it.quantity == null }
    }

    @Test
    fun tappingTheCenterOpensTheUnitChoiceAndKeepsTheQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }

        open("Mehl")
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Gramm")
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertDoesNotExist()
        wheel().performClick()

        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertExists()
        assertEquals(shown("500 g"), stateDescription())
        // A second tap closes the choice again.
        wheel().performClick()
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertDoesNotExist()
        closeDetails()

        waitUntilRead("500 g kept", { items(list).single() }) { it.quantity == "500 g" }
    }

    @Test
    fun aScreenReaderHearsTheUnitWhereTheHeadingNamesNone() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Eier", quantity = "9")
            item(list, "Butter", quantity = "2 package")
        }

        open("Eier")
        assertEquals("9, Einheit Stück", stateDescription())
        closeDetails()
        open("Butter")
        assertEquals(shown("2 Packungen"), stateDescription())
    }

    @Test
    fun aScreenReaderHearsTheUnitBesideUnreadableText() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "etwa zwei")
            // A namesake in another chosen list gives the wheel its unit.
            item(chosen("vorrat", "Vorrat"), "mehl", quantity = "1 kg")
        }

        open("Mehl")
        val state = stateDescription()
        assertTrue("state $state", state.orEmpty().endsWith("Einheit Kilogramm"))
    }

    @Test
    fun aLongUnitStaysWithinTheCenteredNumber() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Kartoffeln", quantity = "1 kg")
        }

        open("Kartoffeln")
        val unit = composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Kilogramm").getUnclippedBoundsInRoot()
        val cell = composeRule.onNodeWithTag(wheelCellTag(wheelState().first)).getUnclippedBoundsInRoot()
        assertTrue("unit $unit within cell $cell", unit.left >= cell.left && unit.right <= cell.right)
    }

    @Test
    fun aScreenReaderOpensTheUnitChoiceByItsClick() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
        }

        open("Mehl")
        wheel().assert(hasClickAction())
        wheel().performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).assertExists()
        // The unit under the center is not read out on its own; the wheel's state holds it.
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility),
        )
    }

    @Test
    fun clearingRemovesTheQuantity() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", quantity = "2")
        }

        open("Milch")
        turnTo(0)
        waitFor("Keine Menge")
        closeDetails()

        waitUntilRead("quantity cleared", { items(list).single() }) { it.quantity == null }
    }

    @Test
    fun aScreenReaderHearsTheQuantityAfterOneStep() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Butter", quantity = "2 package")
        }

        open("Butter")
        assertEquals(shown("2 Packungen"), stateDescription())
        turnTo(wheelState().first + 1)

        waitUntil("3 Packungen announced") { stateDescription() == shown("3 Packungen") }
    }
}
