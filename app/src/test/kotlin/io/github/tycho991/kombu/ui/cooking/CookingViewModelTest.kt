package io.github.tycho991.kombu.ui.cooking

import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.ui.MainDispatcherRule
import io.github.tycho991.kombu.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** Task 3.1 of cooking-mode: spec "Cooking mode starts from the recipe view", "Ticking off ingredients". */
@RunWith(RobolectricTestRunner::class)
class CookingViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private lateinit var app: TestApp

    private val cake = """{"name":"Kuchen","recipeYield":4,
        "recipeIngredient":["Für den Teig:","200 g Mehl","2 Eier","Salz"],
        "recipeInstructions":["200 g Mehl sieben.","Eier unterrühren.","30 Minuten backen."]}"""

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() {
        // Each view model records a cooking start when it is created; that write must end before the database closes.
        try {
            main.stopViewModels()
        } finally {
            app.close()
        }
    }

    private suspend fun synced(text: String): Long = app.store.insert(
        LocalRecipe(
            remoteId = "1",
            base = RemoteRecipe(Json.parseToJsonElement(text) as JsonObject),
            state = RecipeState.SYNCED,
        ),
    ).localId

    private fun cooking(
        localId: Long,
        saved: SavedStateHandle = SavedStateHandle(),
        servings: Int? = null,
        step: Int? = null,
    ) = main.track(CookingViewModel(localId, servings, step, app.recipes, app.timers, saved, Locale.GERMAN))

    private suspend fun CookingViewModel.shown(predicate: (CookingUiState.Shown) -> Boolean = { true }) =
        state.first { it is CookingUiState.Shown && predicate(it) } as CookingUiState.Shown

    @Test
    fun recordsOneStartPerSessionAndNoneFromATimer() = runTest {
        val localId = synced(cake)
        val copy = RemoteRecipe(Json.parseToJsonElement(cake) as JsonObject)
        val other = app.store.insert(LocalRecipe(local = copy, state = RecipeState.CREATED)).localId
        val saved = SavedStateHandle()
        suspend fun starts(): List<Long> = app.recipes.cookingStarts().first()[localId].orEmpty()

        cooking(localId, saved)
        app.recipes.cookingStarts().first { it[localId]?.size == 1 }
        // The same session again, as after a rotation or process death, and the way back from a timer notification.
        cooking(localId, saved)
        cooking(localId, step = 2)
        // A write queued after both: once it is in, any start they had asked for would be too.
        app.recipes.recordCooking(other, 1)
        app.recipes.cookingStarts().first { other in it }
        assertEquals(1, starts().size)

        cooking(localId)
        app.recipes.cookingStarts().first { it[localId]?.size == 2 }
    }

    @Test
    fun startsWithTheServingsOfTheRecipeView() = runTest {
        val localId = synced(cake)

        val shown = cooking(localId, servings = 8).shown()

        assertEquals(8, shown.servings)
        assertEquals("400 g Mehl", shown.ingredients[1].text)
        assertEquals("400 g Mehl sieben.", shown.steps[0].text)
        assertEquals("Kuchen", shown.name)
        assertEquals(0, cooking(localId).initialPage)
    }

    @Test
    fun startsWithTheRecipesServingsAndAtAStepFromANotification() = runTest {
        val view = cooking(synced(cake), step = 3)

        assertEquals(4, view.shown().servings)
        assertEquals(3, view.initialPage)
    }

    @Test
    fun ticksSurviveScalingAndARecreatedViewModel() = runTest {
        val localId = synced(cake)
        val saved = SavedStateHandle()
        val first = cooking(localId, saved)
        first.toggle(1)
        first.toggle(2)
        first.toggle(2)
        first.setServings(2)

        val again = cooking(localId, saved).shown { it.servings == 2 }

        assertEquals(setOf(1), again.ticked)
        assertEquals("100 g Mehl", again.ingredients[1].text)
    }

    @Test
    fun aNewCookingSessionStartsWithoutTicks() = runTest {
        val localId = synced(cake)
        cooking(localId).toggle(1)

        assertTrue(cooking(localId).shown().ticked.isEmpty())
    }

    @Test
    fun returningToTheOverviewRemembersTheStep() = runTest {
        val saved = SavedStateHandle()
        val view = cooking(synced(cake), saved)
        view.setPage(2)
        assertEquals(2, view.initialPage)

        view.returnToOverview(2)

        assertEquals(2, view.shown { it.lastStep != null }.lastStep)
        assertEquals(0, view.initialPage)
        assertEquals(0, cooking(1, saved).initialPage)
    }

    @Test
    fun aRecipeWithoutStepsOrServingsHasOnlyItsIngredients() = runTest {
        val view = cooking(synced("""{"name":"Salat","recipeIngredient":["Salat","Öl"]}"""), servings = 3)

        val shown = view.shown()

        assertTrue(shown.steps.isEmpty())
        assertNull(shown.servings)
        assertEquals(listOf("Salat", "Öl"), shown.ingredients.map { it.text })
    }

    @Test
    fun closesWhenTheRecipeIsDeletedWhileOpen() = runTest {
        val localId = synced(cake)
        val view = cooking(localId)
        view.shown()

        app.recipes.delete(localId)

        assertEquals(CookingUiState.Gone, view.state.first { it == CookingUiState.Gone })
    }

    @Test
    fun servingsStayAtLeastOne() = runTest {
        val view = cooking(synced(cake))
        view.setServings(0)

        assertEquals(1, view.shown { it.servings == 1 }.servings)
    }
}
