package io.github.tycho991.kombu.ui.cooking

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Tasks 3.2 and 3.3 of cooking-mode: the overview and the step pages (spec "Overview", "One step per page"). */
// A tall screen, so that the whole overview is composed; tests of scrolling set a short one.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h2000dp")
class CookingScreenTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val app: TestApp by lazy { apps.create() }
    private val events = mutableListOf<String>()
    private var view: View? = null

    private val cake = """{"name":"Kuchen","recipeYield":4,
        "recipeIngredient":["Für den Teig:","200 g Mehl","2 Eier"],
        "recipeInstructions":["200 g Mehl sieben.","Eier unterrühren.","30 Minuten backen."]}"""

    private fun synced(text: String): Long = runBlocking {
        app.store.insert(
            LocalRecipe(
                remoteId = "1",
                base = RemoteRecipe(Json.parseToJsonElement(text) as JsonObject),
                state = RecipeState.SYNCED,
            ),
        ).localId
    }

    private fun show(localId: Long, locale: Locale = Locale.ENGLISH, servings: Int? = null, step: Int? = null) {
        val cooking = CookingViewModel(localId, servings, step, app.recipes, app.timers, SavedStateHandle(), locale)
        composeRule.setContent {
            view = LocalView.current
            KombuTheme { CookingRoute(viewModel = cooking, onClose = { events += "close" }) }
        }
    }

    private fun waitFor(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun shows(vararg texts: String) = texts.forEach {
        waitFor(it)
        composeRule.onNodeWithText(it).assertIsDisplayed()
    }

    private fun tap(text: String) = composeRule.onNodeWithText(text).performClick()

    @Test
    @Config(qualifiers = "+en")
    fun theOverviewListsIngredientsToTickAndTheSteps() {
        show(synced(cake), servings = 8)

        shows("Kuchen", "8 servings", "Ingredients", "Für den Teig", "400 g Mehl", "4 Eier", "Steps")
        shows("400 g Mehl sieben.", "Eier unterrühren.", "30 Minuten backen.")
        val flour = composeRule.onNode(isToggleable() and hasText("400 g Mehl"))
        flour.assertIsOff()
        flour.performClick()
        // The tick comes back through the view model's background dispatcher.
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodes(
                isToggleable() and hasText("400 g Mehl") and isOn(),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        flour.assertIsOn()
        composeRule.onNode(isToggleable() and hasText("Für den Teig")).assertDoesNotExist()
        assertTrue(view!!.keepScreenOn)
    }

    @Test
    @Config(qualifiers = "+en")
    fun aStepOfTheListOpensItsPage() {
        show(synced(cake))
        shows("Eier unterrühren.")

        tap("Eier unterrühren.")

        shows("Step 2 of 3")
        composeRule.onNodeWithContentDescription("Step 2").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "+en")
    fun nextPreviousAndSegmentsMoveBetweenSteps() {
        show(synced(cake))
        shows("Start cooking")

        tap("Start cooking")
        shows("Step 1 of 3")
        tap("Next step")
        shows("Step 2 of 3")
        composeRule.onNodeWithContentDescription("Step 2").assertIsSelected()
        composeRule.onNodeWithContentDescription("Step 3").assertIsNotSelected()

        composeRule.onNodeWithContentDescription("Step 3").performClick()
        shows("Step 3 of 3", "30 Minuten backen.")
        tap("Back")
        shows("Step 2 of 3")
    }

    @Test
    @Config(qualifiers = "+en")
    fun aSwipeDownReturnsToTheOverviewWhichOffersToContinue() {
        show(synced(cake), step = 2)
        shows("Step 2 of 3")

        composeRule.onRoot().performTouchInput { swipeDown(startY = centerY, endY = bottom) }

        shows("Continue with step 2")
        tap("Continue with step 2")
        shows("Step 2 of 3")
    }

    @Test
    @Config(qualifiers = "en-w400dp-h500dp")
    fun aLongStepScrollsBeforeASwipeDownCounts() {
        val long = List(40) { "Rühren und rühren." }.joinToString(" ")
        show(synced("""{"name":"Brei","recipeIngredient":["Hafer"],"recipeInstructions":["$long"]}"""), step = 1)
        shows("Step 1 of 1")
        val page = composeRule.onNodeWithText(long)
        page.performTouchInput { swipeUp() }

        page.performTouchInput { swipeDown(startY = centerY, endY = centerY + height / 8f) }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue with step 1").assertDoesNotExist()
        assertEquals(1, composeRule.onAllNodesWithText(long).fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "+de")
    fun worksInGerman() {
        show(synced(cake), Locale.GERMAN)
        shows("4 Portionen", "Zutaten", "Zubereitung", "Loskochen")

        tap("Loskochen")
        shows("Schritt 1 von 3", "Nächster Schritt", "Zurück")
        composeRule.onNodeWithContentDescription("Kochmodus schließen").performClick()
        assertEquals(listOf("close"), events)
    }

    @Test
    @Config(qualifiers = "+en")
    fun aRecipeWithoutStepsHasOnlyTheOverview() {
        show(synced("""{"name":"Salat","recipeIngredient":["Kopfsalat"]}"""))

        shows("Salat", "Kopfsalat", "This recipe has no steps.")
        composeRule.onNodeWithText("Start cooking").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Step 1").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w800dp-h400dp-land")
    fun worksInLandscape() {
        show(synced(cake), step = 1)

        shows("Step 1 of 3", "200 g Mehl sieben.", "Next step")
    }

    @Test
    @Config(qualifiers = "+en", fontScale = 2.0f)
    fun followsALargeFontScale() {
        show(synced(cake), step = 3)

        shows("Step 3 of 3", "30 Minuten backen.")
    }

    @Test
    @Config(qualifiers = "+en")
    fun closesWhenTheRecipeIsDeleted() {
        val localId = synced(cake)
        show(localId)
        shows("Kuchen")

        runBlocking { app.recipes.delete(localId) }

        composeRule.waitUntil(TIMEOUT) {
            composeRule.waitForIdle()
            "close" in events
        }
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
