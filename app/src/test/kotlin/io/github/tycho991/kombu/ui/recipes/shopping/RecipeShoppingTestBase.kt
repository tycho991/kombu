package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.shopping.ShoppingTestBase
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The app opened on the view of one recipe, with shopping lists prepared, for the sheet of recipe-shopping. */
abstract class RecipeShoppingTestBase : ShoppingTestBase() {
    /** The content description of the action that opens the sheet, in the test's language. */
    protected open val shopAction: String = "Add to shopping list"

    /** Starts the app on the recipe [name] with [ingredients] for [servings], after [prepare]. */
    protected fun showRecipe(
        name: String,
        ingredients: List<String>,
        servings: Int? = 4,
        prepare: TestApp.() -> Unit = {},
    ) {
        app = apps.create()
        runBlocking { app.shopping.setLastArea(Area.RECIPES) }
        app.prepare()
        val fields = buildMap {
            put("name", JsonPrimitive(name))
            put("recipeIngredient", JsonArray(ingredients.map(::JsonPrimitive)))
            servings?.let { put("recipeYield", JsonPrimitive(it)) }
        }
        val recipe = RemoteRecipe(Json.parseToJsonElement(JsonObject(fields).toString()) as JsonObject)
        runBlocking { app.store.insert(LocalRecipe(remoteId = "1", base = recipe, state = RecipeState.SYNCED)) }
        composeRule.setContent { KombuTheme { KombuApp(app.dependencies) } }
        see(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
    }

    /** Opens the sheet from the recipe view and waits until it shows its title. */
    protected fun openSheet() {
        eventually { count(hasContentDescription(shopAction)) > 0 }
        composeRule.onNodeWithContentDescription(shopAction).performClick()
        eventually { count(hasText(shopAction)) > 0 }
    }

    /**
     * Waits until [condition] holds, letting the main looper run the view model's work in between, which
     * `waitUntil` does not do reliably under Robolectric.
     */
    protected fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within $TIMEOUT ms" }
            Thread.sleep(POLL_MILLIS)
            composeRule.waitForIdle()
        }
    }

    /** Waits until a node with [text] is shown. */
    protected fun see(text: String, substring: Boolean = false) =
        eventually { count(hasText(text, substring = substring)) > 0 }

    /** The names of the rows in the sheet, in order. */
    protected fun rows(): List<String> = composeRule.onAllNodes(isToggleable()).fetchSemanticsNodes().map { node ->
        node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
    }

    /** Whether the row [name] in the sheet is selected. */
    protected fun selected(name: String): Boolean {
        val node = composeRule.onNode(isToggleable() and hasText(name, substring = true)).fetchSemanticsNode()
        return node.config[androidx.compose.ui.semantics.SemanticsProperties.ToggleableState] ==
            androidx.compose.ui.state.ToggleableState.On
    }

    /** Taps the row [name] in the sheet. */
    protected fun toggle(name: String) {
        composeRule.onNode(isToggleable() and hasText(name, substring = true)).performClick()
        composeRule.waitForIdle()
    }

    /** Taps the add button with [label] and waits until the sheet has closed. */
    protected fun add(label: String) {
        composeRule.onNodeWithText(label).performClick()
        eventually { count(hasText(shopAction)) == 0 }
    }

    protected companion object {
        const val TIMEOUT = 5_000L
        const val POLL_MILLIS = 20L
        const val DAY = 24 * 60 * 60 * 1_000L
    }
}
