package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tasks 3.1 to 3.4 of shopping-quantities in German. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class QuantityGermanTest : ShoppingTestBase() {
    @Test
    fun theQuantityIsShownInTheAppLanguageAndSortedByName() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Nudeln")
            item(list, "Milch", quantity = "1.5 l")
            item(list, "Butter", quantity = "2 package")
            item(list, "Petersilie", quantity = "2 bunch")
        }

        waitFor(shown("1,5 l"))
        waitFor(shown("2 Packungen"))
        waitFor(shown("2 Bund"))
        assertTrue(left(shown("1,5 l")) > left("Milch"))
        assertEquals(left("Milch"), left("Nudeln"))
        val order = listOf("Butter", "Milch", "Nudeln", "Petersilie").map(::top)
        assertEquals(order.sorted(), order)
    }

    @Test
    fun theUnitsTheAdditionAndTheConflictViewAreInGerman() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Mehl", quantity = "500 g")
            item(list, "Käse") {
                copy(
                    local = ics("kaese", "Bergkäse", quantity = "1 package"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = ics("kaese", "Gouda"),
                    serverEtag = "\"2\"",
                )
            }
        }

        waitFor("Mehl")
        waitFor("Eintrag hinzufügen")
        composeRule.onNode(hasSetTextAction()).performTextInput("0,5 kg Mehl")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        waitFor("Mehl steht schon auf der Liste")
        composeRule.onNodeWithText(shown("0,5 kg") + " hinzufügen").performClick()
        waitFor(shown("1 kg"))
        assertEquals(
            "1 kg",
            runBlocking { app.tasks.items(list.localId).first() }.single { it.summary == "Mehl" }.quantity,
        )

        composeRule.onNodeWithText("Mehl").performClick()
        waitFor("Menge")
        // The unit spelled out under the center of the wheel, and the units and the typed quantity behind it.
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Kilogramm")
        composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).performClick()
        listOf("Stück", "Gramm", "Liter", "Packungen", "Dosen", "Bund").forEach(::waitFor)
        composeRule.onNodeWithTag(QUANTITY_ENTRY_TAG).performTextInput("0,7 l")
        waitFor(shown("0,7 l"))
        composeRule.onNodeWithTag(WHEEL_UNIT_TAG).assertTextEquals("Liter")
        closeDetails()
        waitUntilRead("0,7 l stored", { runBlocking { app.tasks.items(list.localId).first() } }) { items ->
            items.single { it.summary == "Mehl" }.quantity == "0.7 l"
        }

        composeRule.onNodeWithText("Bergkäse").performClick()
        waitFor(shown("1 Packung"))
        waitFor("Keine Menge")
    }
}
