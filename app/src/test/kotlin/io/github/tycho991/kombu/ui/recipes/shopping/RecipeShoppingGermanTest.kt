package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tasks 4.2 and 4.3 of recipe-shopping in German, with the spec's scenarios. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class RecipeShoppingGermanTest : RecipeShoppingTestBase() {
    override val shopAction: String = "Auf die Einkaufsliste"

    private lateinit var einkauf: LocalTaskList

    @Test
    fun openingTheSheetWithRowsForADough() {
        val dough = listOf(
            "Für den Teig:",
            "200 g Mehl",
            "250 ml lauwarmes Wasser",
            "1 Prise Salz",
            "50 g Mehl, zum Bestäuben",
        )
        showRecipe("Brot", dough) { einkauf = chosen("einkauf", "Einkauf") }
        composeRule.onNodeWithContentDescription("Mehr Portionen").performClick()
        composeRule.onNodeWithContentDescription("Mehr Portionen").performClick()
        see("6 Portionen")

        openSheet()

        see("Für 6 Portionen")
        assertEquals(listOf("Mehl", "Salz"), rows())
        composeRule.onNodeWithText(shown("375 g")).assertExists()
        assertTrue(selected("Mehl"))
        assertFalse(selected("Salz"))
        composeRule.onNodeWithText("Grundvorrat").assertExists()
        composeRule.onNodeWithText("1 Zutat hinzufügen").assertExists()
    }

    @Test
    fun sameNameQuantitiesThatDoNotAddUp() {
        showRecipe("Kuchen", listOf("100 g Butter", "2 EL Butter")) { einkauf = chosen("einkauf", "Einkauf") }
        openSheet()

        assertEquals(listOf("Butter"), rows())
        add("1 Zutat hinzufügen")

        eventually { items(einkauf).isNotEmpty() }
        assertNull(items(einkauf).single().quantity)
    }

    @Test
    fun anotherList() {
        lateinit var drogerie: LocalTaskList
        showRecipe("Badebombe", listOf("200 g Zitronensäure")) {
            einkauf = chosen("einkauf", "Einkauf")
            drogerie = chosen("drogerie", "Drogerie")
            runBlocking { shopping.setLastListId(einkauf.localId) }
        }
        openSheet()

        composeRule.onNodeWithText("Drogerie").performClick()
        composeRule.waitForIdle()
        add("1 Zutat hinzufügen")

        eventually { items(drogerie).isNotEmpty() }
        assertEquals(emptyList<Any>(), items(einkauf))
        assertEquals(drogerie.localId, runBlocking { app.shopping.lastListId.first() })
    }

    @Test
    fun onlyAReadOnlyList() {
        showRecipe("Suppe", listOf("1 Lauch")) { chosen("geteilt", "Geteilt", writable = false) }
        openSheet()

        see("Es gibt keine Einkaufsliste", substring = true)
        composeRule.onNodeWithText("1 Zutat hinzufügen").assertIsNotEnabled()
    }

    @Test
    fun flourAddsUp() {
        showRecipe("Brot", listOf("250 g Mehl")) {
            einkauf = chosen("einkauf", "Einkauf")
            item(einkauf, "Mehl", quantity = "500 g")
        }
        openSheet()

        see("Schon auf der Liste: " + shown("500 g"))
        add("1 Zutat hinzufügen")

        eventually { items(einkauf).single().quantity == "750 g" }
    }

    @Test
    fun nothingToAddUp() {
        showRecipe("Salat", listOf("2 EL Olivenöl")) {
            einkauf = chosen("einkauf", "Einkauf")
            item(einkauf, "Olivenöl")
        }
        openSheet()
        see("Schon auf der Liste · Grundvorrat")
        toggle("Olivenöl")
        add("1 Zutat hinzufügen")

        eventually { "afterLocalChange" in app.sync.calls }
        val oil = items(einkauf).single()
        assertNull(oil.quantity)
        assertEquals(TaskState.SYNCED, oil.state)
    }

    @Test
    fun boughtBeforeAndDeselected() {
        showRecipe("Zwiebelkuchen", listOf("3 Zwiebeln", "4 Eier")) {
            einkauf = chosen("einkauf", "Einkauf")
            bought(einkauf, "Zwiebeln", app.now - 7 * DAY, category = "Obst & Gemüse")
        }
        openSheet()
        toggle("Eier")
        add("1 Zutat hinzufügen")

        eventually { items(einkauf).any { !it.completed } }
        val zwiebeln = items(einkauf).single()
        assertEquals("3", zwiebeln.quantity)
        assertEquals("Obst & Gemüse", zwiebeln.category)
    }

    @Test
    fun messageAndOpeningTheList() {
        showRecipe(
            "Nudeln",
            listOf("500 g Spaghetti", "1 Dose Tomaten", "1 Zwiebel", "2 Zehen Knoblauch", "Basilikum"),
        ) {
            einkauf = chosen("einkauf", "Einkauf")
        }
        openSheet()
        add("5 Zutaten hinzufügen")

        see("5 Zutaten auf „Einkauf“ gesetzt")
        assertEquals(1, app.sync.calls.count { it == "afterLocalChange" })
        composeRule.onNodeWithText("Öffnen").performClick()
        composeRule.waitForIdle()

        see("Spaghetti")
        assertEquals(1, count(hasContentDescription("Liste wechseln") and hasText("Einkauf")))
        assertEquals("Obst & Gemüse", items(einkauf).single { it.summary == "Zwiebel" }.category)
    }
}
