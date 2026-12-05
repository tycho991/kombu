package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.compose.ui.test.assertIsDisplayed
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

/** Tasks 4.2 and 4.3 of recipe-shopping in English: the action, the sheet, adding and the message. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1400dp")
class RecipeShoppingTest : RecipeShoppingTestBase() {
    private lateinit var list: LocalTaskList

    // 4.2 The sheet

    @Test
    fun openingTheSheetForTheShownServings() {
        showRecipe("Pancakes", listOf("For the batter:", "200 g flour", "500 ml water", "1 pinch salt", "2 eggs")) {
            list = chosen("shopping", "Shopping")
        }
        composeRule.onNodeWithContentDescription("More servings").performClick()
        composeRule.onNodeWithContentDescription("More servings").performClick()
        see("6 servings")

        openSheet()

        see("For 6 servings")
        see("flour")
        composeRule.onNodeWithText(shown("300 g")).assertExists()
        composeRule.onNodeWithText("3").assertExists()
        assertEquals(listOf("flour", "salt", "eggs"), rows())
        assertTrue(selected("flour"))
        assertTrue(selected("eggs"))
        assertFalse(selected("salt"))
        composeRule.onNodeWithText("Pantry staple").assertExists()
        composeRule.onNodeWithText("Add 2 ingredients").assertExists()
    }

    @Test
    @Config(qualifiers = "en-w400dp-h640dp")
    fun onASmallScreenTheSheetOpensWithItsButtonInView() {
        val ingredients = listOf(
            "1 leek", "2 carrots", "3 potatoes", "1 onion", "2 apples", "200 g cheese",
            "1 l milk", "4 eggs", "1 lemon", "2 tomatoes", "1 cucumber", "1 bunch parsley",
        )
        showRecipe("Big soup", ingredients) { list = chosen("shopping", "Shopping") }

        openSheet()

        // A half-open sheet would leave the button below the screen, behind the navigation bar on a phone.
        composeRule.onNodeWithText("Add 12 ingredients").assertIsDisplayed()
    }

    @Test
    fun recipeWithoutIngredients() {
        showRecipe("Toast", emptyList()) { chosen("shopping", "Shopping") }
        see("Toast")
        composeRule.waitForIdle()

        assertEquals(0, count(hasContentDescription(shopAction)))
    }

    @Test
    fun anotherList() {
        lateinit var drugstore: LocalTaskList
        showRecipe("Bath bombs", listOf("200 g citric acid")) {
            list = chosen("shopping", "Shopping")
            drugstore = chosen("drugstore", "Drugstore")
            runBlocking { shopping.setLastListId(list.localId) }
        }
        openSheet()
        see("Drugstore")

        composeRule.onNodeWithText("Drugstore").performClick()
        composeRule.waitForIdle()
        add("Add 1 ingredient")

        eventually { items(drugstore).isNotEmpty() }
        assertEquals("200 g", items(drugstore).single().quantity)
        assertEquals(emptyList<Any>(), items(list))
        assertEquals(drugstore.localId, runBlocking { app.shopping.lastListId.first() })
    }

    @Test
    fun onlyAReadOnlyList() {
        showRecipe("Soup", listOf("1 leek")) { chosen("shared", "Shared", writable = false) }
        openSheet()

        see("There is no shopping list you can add to", substring = true)
        composeRule.onNodeWithText("Add 1 ingredient").assertIsNotEnabled()
    }

    @Test
    fun flourAddsUp() {
        showRecipe("Bread", listOf("250 g flour")) {
            list = chosen("shopping", "Shopping")
            item(list, "Flour", quantity = "500 g")
        }
        openSheet()

        see("Already on the list: " + shown("500 g"))
        add("Add 1 ingredient")

        eventually { items(list).single().quantity == "750 g" }
        assertEquals("Flour", items(list).single().summary)
    }

    @Test
    fun nothingToAddUp() {
        showRecipe("Salad", listOf("2 tbsp olive oil")) {
            list = chosen("shopping", "Shopping")
            item(list, "Olive oil")
        }
        openSheet()
        see("Already on the list · Pantry staple")
        toggle("olive oil")
        add("Add 1 ingredient")

        eventually { "afterLocalChange" in app.sync.calls }
        val oil = items(list).single()
        assertNull(oil.quantity)
        assertEquals(TaskState.SYNCED, oil.state)
    }

    @Test
    fun boughtBefore() {
        showRecipe("Onion soup", listOf("3 onions")) {
            list = chosen("shopping", "Shopping")
            bought(list, "Onions", app.now - 7 * DAY, category = "Fruit & vegetables")
        }
        openSheet()
        add("Add 1 ingredient")

        eventually { items(list).any { !it.completed } }
        val onions = items(list).single()
        assertEquals("Onions", onions.summary)
        assertEquals("3", onions.quantity)
        assertEquals("Fruit & vegetables", onions.category)
    }

    @Test
    fun deselectedAndNothingSelected() {
        showRecipe("Omelette", listOf("3 eggs", "50 g cheese")) { list = chosen("shopping", "Shopping") }
        openSheet()
        see("eggs")

        toggle("eggs")
        composeRule.onNodeWithText("Add 1 ingredient").assertExists()
        toggle("cheese")
        composeRule.onNodeWithText("Add 0 ingredients").assertIsNotEnabled()
        toggle("cheese")
        add("Add 1 ingredient")

        eventually { items(list).isNotEmpty() }
        assertEquals(listOf("cheese"), items(list).map { it.summary })
        assertEquals("Cold shelf", items(list).single().category)
    }

    // 4.3 After adding

    @Test
    fun messageAndOpeningTheList() {
        showRecipe("Pasta", listOf("500 g spaghetti", "1 can tomatoes", "1 onion", "2 cloves garlic", "basil")) {
            list = chosen("shopping", "Shopping")
            item(list, "Onion")
        }
        openSheet()
        add("Add 5 ingredients")

        see("5 ingredients put on “Shopping”")
        assertEquals(1, app.sync.calls.count { it == "afterLocalChange" })
        assertEquals(5, items(list).size)
        composeRule.onNodeWithText("Open").performClick()
        composeRule.waitForIdle()

        see("spaghetti")
        composeRule.onNode(hasContentDescription("Switch list") and hasText("Shopping")).assertExists()
        composeRule.onNodeWithText("Onion").assertExists()
    }

    @Test
    fun offline() {
        showRecipe("Rice", listOf("250 g rice")) { list = chosen("shopping", "Shopping") }
        openSheet()
        add("Add 1 ingredient")

        eventually { items(list).isNotEmpty() }
        val rice = items(list).single()
        assertEquals(TaskState.CREATED, rice.state)
        eventually { "afterLocalChange" in app.sync.calls }
    }
}
