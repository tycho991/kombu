package io.github.tycho991.kombu.ui.recipes.list

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.recipes.ConflictKind
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.recipes.UploadError
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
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

/** Task 4.2: the recipe list with search, filters, markers, sort order and empty states, in both languages. */
// A tall screen, so that the lazy list composes every entry.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h2000dp")
class RecipeListTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val status = MutableStateFlow(SyncStatus(lastSuccessAt = 1_000L))
    private val running = MutableStateFlow(false)
    private val app: TestApp by lazy { apps.create(status = status) }
    private val events = mutableListOf<String>()

    private fun json(text: String) = RemoteRecipe(Json.parseToJsonElement(text) as JsonObject)

    private fun recipe(name: String, category: String, keywords: String, extra: String = "") =
        json("""{"name":"$name","recipeCategory":"$category","keywords":"$keywords"$extra}""")

    private fun insert(recipe: LocalRecipe) = runBlocking { app.store.insert(recipe) }

    private fun household() {
        val chana = recipe(
            "Chana Masala",
            "Curry",
            "vegetarisch,indisch",
            ""","recipeIngredient":["400 g Kichererbsen"],"dateModified":"2024-01-01 10:00:00"""",
        )
        insert(LocalRecipe(remoteId = "1", base = chana, state = RecipeState.SYNCED))
        val dal = recipe("Dal", "Curry", "vegetarisch,indisch,vegan", ""","dateModified":"2024-02-01 10:00:00"""")
        insert(LocalRecipe(remoteId = "2", base = dal, state = RecipeState.SYNCED))
        val soup = recipe("Linsensuppe", "Suppe & Eintopf", "vegetarisch", ""","dateModified":"2025-06-01 10:00:00"""")
        insert(LocalRecipe(remoteId = "3", base = soup, state = RecipeState.SYNCED))
    }

    private fun attention() {
        val goulash = recipe("Gulasch", "Eintopf", "")
        insert(
            LocalRecipe(
                remoteId = "4",
                base = goulash,
                local = goulash,
                server = goulash,
                state = RecipeState.CONFLICT,
                conflict = ConflictKind.BOTH_CHANGED,
            ),
        )
        insert(
            LocalRecipe(
                local = recipe("Pizza", "Backen", ""),
                state = RecipeState.CREATED,
                uploadError = UploadError.NAME_TAKEN,
            ),
        )
        val quiche = recipe("Quiche", "Backen", "")
        insert(LocalRecipe(remoteId = "6", base = quiche, local = quiche, state = RecipeState.CHANGED))
    }

    private fun viewModel(
        locale: Locale = Locale.ENGLISH,
        saved: SavedStateHandle = SavedStateHandle(),
        computation: CoroutineDispatcher = Dispatchers.IO,
    ) = RecipeListViewModel(app.recipes, app.browse, status, running, saved, locale, computation)

    private fun show(locale: Locale = Locale.ENGLISH, computation: CoroutineDispatcher = Dispatchers.IO) {
        val list = viewModel(locale, computation = computation)
        composeRule.setContent {
            KombuTheme {
                RecipeListRoute(
                    viewModel = list,
                    onOpenRecipe = { events += "open $it" },
                    onCreate = { events += "create" },
                    onOpenSettings = { events += "settings" },
                    onSyncNow = { events += "syncNow" },
                )
            }
        }
    }

    private fun waitFor(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitUntilGone(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }

    private fun shows(vararg texts: String) = texts.forEach {
        waitFor(it)
        composeRule.onNodeWithText(it).assertIsDisplayed()
    }

    /** Lets [query] run until [text] shows; Room delivers on its own thread, so one advance may not be enough. */
    private fun runQueryUntilShown(query: TestDispatcher, text: String) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() &&
            System.currentTimeMillis() < deadline
        ) {
            query.scheduler.advanceUntilIdle()
            composeRule.waitForIdle()
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun top(text: String) = composeRule.onNodeWithText(text).getBoundsInRoot().top

    @Test
    @Config(qualifiers = "+en")
    fun showsEveryRecipeWithItsCategory() {
        household()
        show()

        shows("Chana Masala", "Dal", "Linsensuppe", "Suppe & Eintopf")
        assertTrue(top("Chana Masala") < top("Dal"))
        composeRule.onNodeWithText("Dal").performClick()
        // The merged tree is what screen readers read: the button must carry its label there.
        composeRule.onNode(hasClickAction() and hasContentDescription("New recipe")).performClick()
        composeRule.onNodeWithContentDescription("Account").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Settings").performClick()
        assertEquals("create", events[1])
        assertEquals("settings", events[2])
        assertTrue(events[0].startsWith("open "))
    }

    @Test
    @Config(qualifiers = "+en")
    fun marksPendingConflictAndRefusedRecipes() {
        household()
        attention()
        show()

        shows("Quiche")
        composeRule.onNodeWithContentDescription("Not uploaded yet").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Changed in two places").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Needs attention").assertIsDisplayed()
        assertEquals(1, composeRule.onAllNodesWithContentDescription("Not uploaded yet").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "+de")
    fun marksRecipesInGerman() {
        attention()
        show(Locale.GERMAN)

        shows("Quiche")
        composeRule.onNodeWithContentDescription("Noch nicht hochgeladen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("An zwei Stellen geändert").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Zu klären").assertIsDisplayed()
        shows("Zu klären", "Rezepte")
        composeRule.onNodeWithText("Neues Rezept", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun searchesAndClearsTheSearch() {
        household()
        show()
        shows("Dal")

        composeRule.onNodeWithText("Search recipes").performTextInput("kichererbsen")
        waitUntilGone("Dal")
        shows("Chana Masala")

        composeRule.onNodeWithContentDescription("Clear search").performClick()
        shows("Dal")
        composeRule.onNodeWithText("Search recipes").performTextInput("pancakes")
        shows("Nothing found.")
        composeRule.onNodeWithText("Clear search and filters").performClick()
        shows("Chana Masala", "Dal", "Linsensuppe")
    }

    @Test
    @Config(qualifiers = "+en")
    fun keepsEveryKeystrokeWhileTheQueryRuns() {
        household()
        val query = StandardTestDispatcher()
        show(computation = query)

        // Found on the emulator: a field fed from the query result lost keys and its cursor. Here the query does
        // not run until the scheduler advances, so the field must show the keys without it.
        "linsen".forEach { key -> composeRule.onNode(hasSetTextAction()).performTextInput("$key") }
        composeRule.onNode(hasSetTextAction()).assertTextEquals("linsen")

        runQueryUntilShown(query, "Linsensuppe")
        // In the list itself; the focused field also suggests it (spec "Recipe suggestions").
        composeRule.onNode(hasText("Linsensuppe") and !hasAnyAncestor(hasContentDescription("Suggested recipes")))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Dal").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+de")
    fun reportsNothingFoundInGerman() {
        household()
        show(Locale.GERMAN)
        shows("Dal")

        composeRule.onNodeWithText("Rezepte durchsuchen").performTextInput("creme brulee")

        shows("Nichts gefunden.", "Suche und Filter zurücksetzen")
    }

    @Test
    @Config(qualifiers = "+en")
    fun filtersByCategory() {
        household()
        show()
        shows("Linsensuppe")

        composeRule.onNodeWithText("Category").performClick()
        composeRule.onNode(hasText("Curry") and hasAnyAncestor(isPopup())).performClick()

        waitUntilGone("Linsensuppe")
        shows("Chana Masala", "Dal")
    }

    @Test
    @Config(qualifiers = "+en")
    fun filtersByTwoKeywords() {
        household()
        show()
        shows("Linsensuppe")

        composeRule.onNodeWithText("Keywords").performClick()
        composeRule.onNodeWithText("vegetarisch").performClick()
        composeRule.onNodeWithText("indisch").performClick()

        waitUntilGone("Linsensuppe")
        shows("Chana Masala", "Dal", "2 keywords")
    }

    @Test
    @Config(qualifiers = "+en")
    fun theAttentionFilterShowsConflictsAndRefusedUploads() {
        household()
        attention()
        show()
        shows("Quiche")

        composeRule.onNodeWithText("Needs attention").performClick()

        waitUntilGone("Quiche")
        shows("Gulasch", "Pizza")
        composeRule.onNodeWithText("Dal").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+en")
    fun theStatusSheetLeadsToTheTwoRecipesThatNeedAttention() {
        household()
        attention()
        show()
        shows("Quiche")

        composeRule.onNode(hasContentDescription("Sync: 2 need attention", substring = true)).performClick()
        composeRule.onNodeWithText("Show 2 recipes").performClick()

        waitUntilGone("Quiche")
        shows("Gulasch", "Pizza")
        composeRule.onNodeWithText("Dal").assertDoesNotExist()
        composeRule.onNodeWithText("Show 2 recipes").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+en")
    fun pullingTheListDownSyncs() {
        household()
        show()
        shows("Dal")

        composeRule.onNodeWithText("Dal").performTouchInput { swipeDown(startY = centerY, endY = centerY + PULL) }

        composeRule.waitUntil(TIMEOUT) { "syncNow" in events }
    }

    @Test
    @Config(qualifiers = "+en")
    fun theIndicatorStaysUntilTheQueuedSyncStartsAndGoesWithoutOne() {
        household()
        show()
        shows("Dal")
        val spinning = SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )

        composeRule.onNodeWithText("Dal").performTouchInput { swipeDown(startY = centerY, endY = centerY + PULL) }

        // The scheduler has only queued the sync: running is still false, and the indicator holds.
        composeRule.waitUntil(TIMEOUT) { "syncNow" in events }
        composeRule.onNode(spinning).assertExists()
        // No sync starts, as without a network: the indicator goes after a moment.
        composeRule.waitUntil(TIMEOUT) { composeRule.onAllNodes(spinning).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    @Config(qualifiers = "+en")
    fun anEmptyListCanBePulledDownToo() {
        status.value = SyncStatus(problem = SyncProblem.Offline)
        show()
        shows("No recipes are on this device yet.")

        composeRule.onNodeWithText("No recipes are on this device yet.").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + PULL)
        }

        composeRule.waitUntil(TIMEOUT) { "syncNow" in events }
    }

    @Test
    @Config(qualifiers = "+en")
    fun noStatusBarIsAboveTheList() {
        household()
        show()
        shows("Dal")

        composeRule.onNodeWithText("Synced", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Sync now").assertDoesNotExist()
        composeRule.onNode(hasContentDescription("Sync: All synced. Show details.")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun sortsByNameOrByLastChange() {
        household()
        show()
        shows("Linsensuppe")
        assertTrue(top("Chana Masala") < top("Linsensuppe"))

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNode(hasText("Sort by name") and isSelected()).assertExists()
        composeRule.onNode(hasText("Sort by last change") and isNotSelected()).performClick()

        composeRule.waitUntil(TIMEOUT) { top("Linsensuppe") < top("Dal") }
        assertTrue(top("Dal") < top("Chana Masala"))
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNode(hasText("Sort by last change") and isSelected()).assertExists()
        composeRule.onNodeWithText("Sort by name").performClick()
        composeRule.waitUntil(TIMEOUT) { top("Chana Masala") < top("Dal") }
    }

    @Test
    @Config(qualifiers = "+en")
    fun explainsTheDownloadBeforeTheFirstSync() {
        status.value = SyncStatus()
        running.value = true
        show()

        shows("Your recipes are being downloaded…")
        // Its own progress only, without the pull indicator above it.
        val spinning = SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )
        assertEquals(1, composeRule.onAllNodes(spinning).fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "+en")
    fun explainsAFailedFirstSync() {
        status.value = SyncStatus(problem = SyncProblem.Offline)
        show()

        shows("No recipes are on this device yet.")
        composeRule.onNodeWithText("the server cannot be reached", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun offersToCreateTheFirstRecipe() {
        show()

        shows("There are no recipes yet.")
        composeRule.onNodeWithText("Create a recipe").performClick()
        assertEquals(listOf("create"), events)
    }

    @Test
    @Config(qualifiers = "+de")
    fun explainsEmptyListsInGerman() {
        status.value = SyncStatus()
        running.value = true
        show(Locale.GERMAN)
        shows("Deine Rezepte werden heruntergeladen …")

        composeRule.runOnIdle {
            running.value = false
            status.value = SyncStatus(lastSuccessAt = 1_000L)
        }
        shows("Es gibt noch keine Rezepte.", "Rezept anlegen")

        composeRule.runOnIdle { status.value = SyncStatus(problem = SyncProblem.Offline) }
        shows("Auf diesem Gerät sind noch keine Rezepte.")
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val POLL_MILLIS = 20L

        /** Further than the refresh threshold of the pull-to-refresh box. */
        const val PULL = 900f
    }
}
