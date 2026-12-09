package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 3.1 to 3.4 of shopping-suggestions in German, with the spec's scenarios; the suggestions as the list above the
 * field of thumb-reach-layout (task 4.3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class ShoppingSuggestionsGermanTest : ShoppingTestBase() {
    override val suggestionsLabel: String = "Vorschläge"

    private fun type(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.waitForIdle()
    }

    @Test
    fun groupsAndStoreOrder() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch", "Kühlregal")
            item(list, "Joghurt", "Kühlregal")
            item(list, "Brot", "Bäcker")
            item(list, "Batterien")
            item(list, "Erbsen", "Tiefkühl")
            item(list, "Äpfel", "Obst & Gemüse")
        }
        // The items may arrive and settle in more than one frame; read the order once all of them stand in it.
        val names = listOf("Äpfel", "Joghurt", "Milch", "Erbsen", "Brot", "Batterien")
        waitUntilRead("all items in store order", { names.map(::top) }) { it == it.sorted() }
        assertEquals("Ohne Kategorie", categoryOf("Batterien"))
        assertNoGroupHeaders("Obst & Gemüse", "Kühlregal", "Tiefkühl", "Bäcker", "Ohne Kategorie")
    }

    @Test
    fun historyFirstThenTheCatalogAndAWordOfTheName() {
        start {
            val list = chosen("einkauf", "Einkauf")
            bought(list, "Mehl", app.now - DAY)
            (1..4).forEach { bought(list, "Milch", app.now - it * 7 * DAY, uid = "milch-$it") }
            bought(list, "Griechischer Joghurt", app.now - DAY)
        }
        waitFor("Eintrag hinzufügen")

        type("m")
        waitUntilRead("Milch and Mehl suggested first, then Magerquark", ::suggestions) {
            it.take(3) == listOf("Milch", "Mehl", "Magerquark")
        }

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        type("jo")
        waitUntilRead("Griechischer Joghurt suggested first", ::suggestions) {
            it.firstOrNull() == "Griechischer Joghurt"
        }
    }

    @Test
    fun aCatalogItemGetsItsGroupAndAQuantityTypedWithASuggestion() {
        lateinit var list: LocalTaskList
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Eintrag hinzufügen")

        composeRule.onNode(hasSetTextAction()).performTextInput("Äpfel")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        waitForCategory("Äpfel", "Obst & Gemüse")

        type("2 mi")
        waitUntilRead("Milch suggested", ::suggestions) { "Milch" in it }
        composeRule.onNodeWithText("Milch").performClick()

        waitForCategory("Milch", "Kühlregal")
        val milch = items(list).single { it.summary == "Milch" }
        assertEquals("2", milch.quantity)
        assertEquals(listOf("Kühlregal"), milch.categories)
        assertEquals(listOf("Obst & Gemüse"), items(list).single { it.summary == "Äpfel" }.categories)
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1_000L
    }
}
