package io.github.tycho991.kombu.ui.recipes.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.ui.sync.SyncLightState
import io.github.tycho991.kombu.ui.sync.formatTime
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Task 4.5 of shopping-list-layout: the status light in the recipe list's title bar and its sheet, per language
 * (spec recipe-browsing, "Sync status light", and recipe-sync, "Sync status"). These are the former tests of the
 * sync status screen and the sync status bar.
 */
@RunWith(RobolectricTestRunner::class)
class RecipeSyncSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var sync by mutableStateOf(RecipeSyncState())
    private val events = mutableListOf<String>()
    private val synced = 1_700_000_000_000L
    private val light = hasContentDescription("Sync:", substring = true) or
        hasContentDescription("Abgleich:", substring = true)

    private fun show(darkTheme: Boolean = false) {
        val actions = RecipeListActions(
            onSyncNow = { events += "syncNow" },
            onSignInAgain = { events += "signInAgain" },
            onShowAttention = { events += "attention" },
        )
        composeRule.setContent {
            KombuTheme(darkTheme = darkTheme) {
                RecipeListScreen(RecipeListUiState(loading = false, sync = sync), actions = actions)
            }
        }
    }

    private fun open() {
        composeRule.onNode(light).performClick()
        composeRule.waitForIdle()
    }

    /** What the light tells a screen reader. */
    private fun description(): String? = composeRule.onNode(light).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun text(value: String) = composeRule.onNodeWithText(value, substring = true).assertIsDisplayed()

    private fun absent(value: String) = composeRule.onNodeWithText(value, substring = true).assertDoesNotExist()

    private fun assertProblems(messages: Map<SyncProblem, String>) {
        messages.forEach { (problem, message) ->
            sync = RecipeSyncState(SyncStatus(recipeCount = 2, lastSuccessAt = synced, problem = problem))
            text(message)
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun everythingSyncedIsGreenAndTheSheetShowsTimeAndCountOnly() {
        sync = RecipeSyncState(SyncStatus(recipeCount = 3, lastSuccessAt = synced))
        show()

        assertEquals(SyncLightState.GREEN, sync.light.state)
        assertEquals("Sync: All synced. Show details.", description())
        open()
        text("Last synced: ${formatTime(synced, Locale.ENGLISH)}")
        text("3 recipes on this device")
        absent("not uploaded")
        absent("two places")
        absent("Show")
        composeRule.onNodeWithText("Sync now").performClick()
        assertEquals(listOf("syncNow"), events)
    }

    @Test
    @Config(qualifiers = "en")
    fun offlineWithTwoPendingChangesIsYellow() {
        sync = RecipeSyncState(
            SyncStatus(recipeCount = 3, pendingCount = 2, lastSuccessAt = synced, problem = SyncProblem.Offline),
        )
        show()

        assertEquals(SyncLightState.YELLOW, sync.light.state)
        assertEquals("Sync: Offline · 2 changes waiting. Show details.", description())
        open()
        text("the server cannot be reached")
        text("2 changes are not uploaded yet.")
    }

    @Test
    @Config(qualifiers = "en")
    fun rejectedCredentialsAreRedAndTheSheetOffersTheSignIn() {
        sync = RecipeSyncState(SyncStatus(recipeCount = 3, problem = SyncProblem.CredentialsRejected))
        show()

        assertEquals(SyncLightState.RED, sync.light.state)
        assertEquals("Sync: Sign in again to keep syncing. Show details.", description())
        open()
        text("no longer accepts Kombu's app password")
        absent("Sync now")
        composeRule.onNodeWithText("Sign in again").performClick()
        assertEquals(listOf("signInAgain"), events)
        composeRule.waitForIdle()
        absent("no longer accepts")
    }

    @Test
    @Config(qualifiers = "en")
    fun twoConflictsAreRedAndTheSheetLeadsToThem() {
        sync = RecipeSyncState(
            SyncStatus(recipeCount = 5, conflictCount = 2, lastSuccessAt = synced),
            attentionCount = 2,
        )
        show()

        assertEquals(SyncLightState.RED, sync.light.state)
        open()
        text("2 recipes were changed in two places")
        composeRule.onNodeWithText("Show 2 recipes").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("attention"), events)
        absent("Show 2 recipes")
    }

    @Test
    @Config(qualifiers = "en")
    fun showsTheStateAfterASyncInEnglish() {
        sync = RecipeSyncState(SyncStatus(recipeCount = 1, pendingCount = 3, conflictCount = 1, lastSuccessAt = synced))
        show()
        open()

        text("1 recipe on this device")
        text("Last synced: ${formatTime(synced, Locale.ENGLISH)}")
        text("3 changes are not uploaded yet.")
        text("1 recipe was changed in two places and needs your decision.")
    }

    @Test
    @Config(qualifiers = "en")
    fun showsARunningSyncInEnglish() {
        sync = RecipeSyncState(SyncStatus(recipeCount = 64), running = true)
        show()
        open()

        composeRule.onNode(hasText("Syncing…")).assertIsDisplayed()
        composeRule.onNodeWithText("Sync now").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "en")
    fun aRedLightKeepsItsStateInTheWordsWhileASyncRuns() {
        sync = RecipeSyncState(SyncStatus(recipeCount = 5, conflictCount = 2), running = true, attentionCount = 2)
        show()

        assertEquals(SyncLightState.RED, sync.light.state)
        assertEquals("Sync: 2 need attention, syncing. Show details.", description())
    }

    @Test
    @Config(qualifiers = "de")
    fun aRedLightKeepsItsStateInTheWordsWhileASyncRunsInGerman() {
        sync = RecipeSyncState(SyncStatus(problem = SyncProblem.CredentialsRejected), running = true)
        show()

        assertEquals(
            "Abgleich: Erneut anmelden, um weiter abzugleichen, wird abgeglichen. Details zeigen.",
            description(),
        )
    }

    @Test
    @Config(qualifiers = "en")
    fun showsEveryProblemInEnglish() {
        show()
        open()
        assertProblems(
            mapOf(
                SyncProblem.Offline to "server cannot be reached",
                SyncProblem.ServerError(503) to "(HTTP 503)",
                SyncProblem.CookbookMissing to "Cookbook app is not available",
                SyncProblem.CookbookTooOld(
                    "0.10.2",
                ) to "needs Cookbook 0.10.3 or newer to sync, but your Nextcloud has Cookbook 0.10.2",
                SyncProblem.CredentialsRejected to "no longer accepts Kombu's app password",
            ),
        )
        text("Last synced: ${formatTime(synced, Locale.ENGLISH)}")
    }

    @Test
    @Config(qualifiers = "de")
    fun showsTheStatusInGerman() {
        sync = RecipeSyncState(
            SyncStatus(recipeCount = 2, pendingCount = 1, conflictCount = 2, lastSuccessAt = synced),
            attentionCount = 2,
        )
        show()

        assertEquals("Abgleich: 2 zu klären. Details zeigen.", description())
        open()
        text("2 Rezepte auf diesem Gerät")
        text("Zuletzt abgeglichen: ${formatTime(synced, Locale.GERMAN)}")
        text("1 Änderung ist noch nicht hochgeladen.")
        text("2 Rezepte wurden an zwei Stellen geändert")
        text("2 Rezepte zeigen")
        text("Jetzt abgleichen")

        sync = RecipeSyncState(running = true)
        text("Noch nicht abgeglichen.")
        composeRule.onNode(hasText("Wird abgeglichen …")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de")
    fun showsEveryProblemInGerman() {
        show()
        open()
        assertProblems(
            mapOf(
                SyncProblem.Offline to "Server ist nicht erreichbar",
                SyncProblem.ServerError(503) to "(HTTP 503)",
                SyncProblem.CookbookMissing to "App Cookbook ist für dein Konto nicht verfügbar",
                SyncProblem.CookbookTooOld("0.10.2") to "braucht zum Abgleichen Cookbook 0.10.3 oder neuer",
                SyncProblem.CredentialsRejected to "akzeptiert das App-Passwort von Kombu nicht mehr",
            ),
        )
        composeRule.onNode(hasText("Erneut anmelden")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr")
    fun fallsBackToEnglishForUnsupportedLanguage() {
        show()
        open()
        text("Not synced yet.")
    }

    @Test
    @Config(qualifiers = "en-night")
    fun rendersInDarkTheme() {
        show(darkTheme = true)
        open()
        text("0 recipes on this device")
    }
}
