package io.github.tycho991.kombu.ui.recipes.link

import android.content.Intent
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import io.github.tycho991.kombu.ui.FakeAccountService
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.appLink
import io.github.tycho991.kombu.ui.testCredentials
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.milliseconds

/**
 * Tasks 3.1, 3.2 and 3.4 of recipe-from-link: the share routing of a link, the link import screen and the import
 * through Cookbook (spec recipe-import "Share target", "Loading a recipe page", "Page without a readable recipe",
 * "Import through Cookbook"). The pages and links are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class LinkImportTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var link by mutableStateOf<AppLink?>(null)
    private var handled = 0
    private val pageUrl = "https://example.org/rezepte/linsensuppe"

    private var back: OnBackPressedDispatcher? = null

    private fun show(accounts: FakeAccountService = FakeAccountService(signedIn = testCredentials)): TestApp {
        val app = apps.create(accounts)
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(app.dependencies, link = link, onLinkHandled = { handled++ }) }
        }
        return app
    }

    private fun pressBack() = composeRule.runOnUiThread { checkNotNull(back).onBackPressed() }

    private fun shows(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun absent(text: String): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()
    }

    /** Waits until [condition] holds, letting the app's coroutines run meanwhile. */
    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in time" }
            composeRule.waitForIdle()
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun startImport(app: TestApp) {
        shows("Search recipes")
        link = AppLink.ImportLink(pageUrl)
        eventually { app.links.loaded.isNotEmpty() || !app.links.online }
    }

    private fun recipeCount(app: TestApp): Int = runBlocking { app.recipes.recipes().first().size }

    // 3.1: share routing

    @Test
    fun aSharedLinkBecomesALinkImportAndACardStaysText() {
        fun send(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val card = "Linsensuppe\n\nZUTATEN\n• 200 g Linsen\n\nNOTIZEN\nNach $pageUrl"

        assertEquals(AppLink.ImportLink(pageUrl), send(pageUrl).appLink())
        assertEquals(AppLink.ImportLink(pageUrl), send("Linsensuppe – Beispielseite\n$pageUrl").appLink())
        assertEquals(AppLink.Import(card), send(card).appLink())
    }

    @Test
    fun aSharedLinkOpensTheLinkImport() {
        val app = show()
        app.links.pageAnswer = CompletableDeferred()

        startImport(app)

        shows("Loading the recipe from example.org")
        composeRule.onNodeWithText("Cancel").assertExists()
        assertEquals(listOf(pageUrl), app.links.loaded)
        assertEquals(1, handled)
    }

    @Test
    fun theSameLinkSharedAgainStartsOverWithOneImport() {
        val app = show()
        app.links.pageAnswer = CompletableDeferred()
        startImport(app)
        shows("Loading the recipe from example.org")

        link = null
        composeRule.waitForIdle()
        link = AppLink.ImportLink(pageUrl)
        eventually { handled == 2 && app.links.loaded.size == 2 }

        assertEquals(listOf(pageUrl, pageUrl), app.links.loaded)
        composeRule.onNodeWithText("Cancel").performClick()
        shows("Search recipes")
        assertTrue(absent("Loading the recipe"))
    }

    @Test
    fun aLinkSharedAgainAfterGoingOnlineIsLoadedAgain() {
        val app = show()
        app.links.online = false
        startImport(app)
        shows("The page cannot be loaded while the device is offline.")

        app.links.online = true
        link = null
        composeRule.waitForIdle()
        link = AppLink.ImportLink(pageUrl)

        shows("Kombu found no recipe on this page.")
        assertEquals(listOf(pageUrl), app.links.loaded)
        assertTrue(absent("offline"))
        composeRule.onNodeWithText("Cancel").performClick()
        shows("Search recipes")
    }

    @Test
    fun aLinkSharedWhileSignedOutStartsAfterTheLogin() {
        val app = show(FakeAccountService())
        app.links.pageAnswer = CompletableDeferred()
        link = AppLink.ImportLink(pageUrl)
        composeRule.waitForIdle()
        assertEquals(0, handled)

        app.accounts.accountState.value = testCredentials

        shows("Loading the recipe from example.org")
        assertEquals(1, handled)
    }

    // 3.2: loading and failures

    @Test
    fun loadingCanBeCancelled() {
        val app = show()
        app.links.pageAnswer = CompletableDeferred()
        startImport(app)
        shows("Loading the recipe from example.org")

        composeRule.onNodeWithText("Cancel").performClick()

        shows("Search recipes")
        assertTrue(absent("Loading the recipe"))
        assertEquals(0, recipeCount(app))
    }

    @Test
    fun aTooLargePageIsNotReadAndCookbookIsOffered() {
        val app = show()
        app.links.page = PageResult.TooLarge

        startImport(app)

        shows("The page is too large to read.")
        composeRule.onNodeWithText("Import with Cookbook").assertExists()
    }

    @Test
    fun aPageWithoutRecipeDataOffersCookbookAndCancelling() {
        val app = show()

        startImport(app)

        shows("Kombu found no recipe on this page.")
        composeRule.onNodeWithText("Import with Cookbook").assertExists()
        composeRule.onNodeWithText("Cookbook reads the page on your server and saves the recipe right away.")
            .assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        shows("Search recipes")
        assertEquals(0, recipeCount(app))
    }

    @Test
    fun offlineTheImportSaysSoAndOffersNoCookbook() {
        val app = show()
        app.links.online = false

        startImport(app)

        shows("The page cannot be loaded while the device is offline.")
        assertTrue(absent("Import with Cookbook"))
        assertEquals(emptyList<String>(), app.links.loaded)
    }

    @Test
    fun aRecipePageOpensTheEditor() {
        val app = show()
        app.links.page = PageResult.Page(RECIPE_PAGE, pageUrl)

        startImport(app)

        shows("Imported from example.org. Check the fields before saving.")
        shows("Linsensuppe")
        shows("No servings found.")
        assertEquals(0, recipeCount(app))
    }

    // 3.4: the import through Cookbook

    @Test
    fun aRecipeCookbookImportedOpensWhenTheSyncBringsIt() {
        val app = show()
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("77"))
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        eventually { "syncAfterServerChange" in app.sync.calls }
        assertEquals(listOf(pageUrl), app.links.imported)
        app.insert("""{"name":"Linsensuppe","recipeIngredient":["200 g rote Linsen"]}""", remoteId = "77")
        shows("200 g rote Linsen")
        assertTrue(absent("Kombu found no recipe"))
    }

    @Test
    fun whileWaitingASyncIsAskedForOnceMoreAndNoMore() {
        val app = show()
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("80"))
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        // The first request, and once more since no sync runs and the recipe is missing.
        eventually { requests(app) == 2 }
        app.sync.running.value = true
        composeRule.waitForIdle()
        app.sync.running.value = false
        composeRule.waitForIdle()
        assertEquals(2, requests(app))
        app.insert("""{"name":"Linsensuppe","recipeIngredient":["200 g rote Linsen"]}""", remoteId = "80")
        shows("200 g rote Linsen")
    }

    private fun requests(app: TestApp) = app.sync.calls.count { it == "syncAfterServerChange" }

    @Test
    fun anExistingNameIsReportedAndNothingChanges() {
        val app = show()
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Exists)
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        shows("Cookbook already has a recipe of that name. Nothing was changed.")
        assertTrue(absent("Import with Cookbook"))
        composeRule.onNodeWithText("Cancel").assertExists()
        assertEquals(0, recipeCount(app))
        assertTrue(app.sync.calls.none { it.startsWith("sync") })
    }

    @Test
    fun aRefusalIsReportedWithCookbooksMessageAndNothingIsStored() {
        val app = show()
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Refused("No recipe found"))
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        shows("Cookbook could not import this page either. Nothing was saved.")
        shows("Cookbook: No recipe found")
        assertEquals(0, recipeCount(app))
    }

    @Test
    fun aFailedRequestCanBeTriedAgain() {
        val app = show()
        app.links.cookbook = NextcloudResult.Failure(NextcloudError.Unreachable)
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        eventually { app.links.imported.size == 1 }
        composeRule.onNodeWithText("Import with Cookbook").assertExists()
    }

    @Test
    fun whenTheWaitRunsOutTheRecipeComesWithTheNextSync() {
        val app = show()
        app.links.recipeWait = 200.milliseconds
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("78"))
        startImport(app)
        shows("Kombu found no recipe on this page.")

        composeRule.onNodeWithText("Import with Cookbook").performClick()

        shows("Cookbook saved the recipe. It will appear after the next sync.")
        shows("Search recipes")
        assertTrue(absent("Kombu found no recipe"))
    }

    // Task 2.3 of outside-link-guards: a link import acts only while it is on the back stack (spec navigation).

    @Test
    fun backWhileThePageLoadsOpensNoEditor() {
        val app = show()
        val page = CompletableDeferred<PageResult>()
        app.links.pageAnswer = page
        startImport(app)
        shows("Loading the recipe from example.org")

        // The recipe is read while the import slides out after back.
        composeRule.mainClock.autoAdvance = false
        pressBack()
        composeRule.mainClock.advanceTimeByFrame()
        page.complete(PageResult.Page(RECIPE_PAGE, pageUrl))
        Thread.sleep(READ_MILLIS)
        composeRule.mainClock.advanceTimeByFrame()
        repeat(TRANSITION_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true

        shows("Search recipes")
        assertTrue(absent("Imported from example.org"))
        assertTrue(absent("Loading the recipe"))
        assertFalse("a screen is open above the list", checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun anImportOfTheRecipeOpenBelowShowsItsViewOnce() {
        val app = show()
        app.insert("""{"name":"Linsensuppe","recipeIngredient":["200 g rote Linsen"]}""", remoteId = "77")
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("77"))
        shows("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()
        shows("200 g rote Linsen")

        link = AppLink.ImportLink(pageUrl)
        shows("Kombu found no recipe on this page.")
        composeRule.onNodeWithText("Import with Cookbook").performClick()

        shows("200 g rote Linsen")
        assertTrue(absent("Kombu found no recipe"))
        pressBack()
        shows("Search recipes")
        assertFalse("a second recipe view is below", checkNotNull(back).hasEnabledCallbacks())
    }

    /** Review of outside-link-guards: the screens below an import stay in place (spec navigation, design D1). */
    @Test
    fun anImportOfTheRecipeBeingCookedOpensAViewAboveCookingMode() {
        val app = show()
        app.insert(
            """{"name":"Linsensuppe","recipeIngredient":["200 g rote Linsen"],"recipeInstructions":["Kochen."]}""",
            remoteId = "77",
        )
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("77"))
        shows("Linsensuppe")
        composeRule.onNodeWithText("Linsensuppe").performClick()
        showsRecipeView()
        composeRule.onNode(hasContentDescription("Cook")).performClick()
        shows("Start cooking")

        link = AppLink.ImportLink(pageUrl)
        shows("Kombu found no recipe on this page.")
        composeRule.onNodeWithText("Import with Cookbook").performClick()

        showsRecipeView()
        pressBack()
        shows("Start cooking")
        pressBack()
        showsRecipeView()
        pressBack()
        shows("Search recipes")
        assertFalse("a screen is open above the list", checkNotNull(back).hasEnabledCallbacks())
    }

    /**
     * Task 2.2 of no-equal-keys: cook from a recipe view a link opened above the recipe's view and cooking mode. A
     * cooking mode of its own opens, and the earlier one keeps its step (spec navigation, "A tap opens a screen of its
     * own when an equal one is further down").
     */
    @Test
    fun cookFromAViewALinkOpenedOpensACookingModeOfItsOwn() {
        val app = show()
        insertSoup(app)
        composeRule.onNodeWithText("Linsensuppe").performClick()
        showsRecipeView()
        composeRule.onNode(hasContentDescription("Cook")).performClick()
        composeRule.onNodeWithText("Start cooking").performClick()
        shows("Step 1 of 1")
        importSoupAgain()
        showsRecipeView()

        composeRule.onNode(hasContentDescription("Cook")).performClick()

        shows("Start cooking")
        assertTrue(absent("Step 1 of 1"))
        pressBack()
        showsRecipeView()
        pressBack()
        shows("Step 1 of 1")
        pressBack()
        showsRecipeView()
        pressBack()
        shows("Search recipes")
        assertFalse("a screen is open above the list", checkNotNull(back).hasEnabledCallbacks())
    }

    /** Task 2.2 of no-equal-keys: a second editor of the recipe leaves the first with its unsaved name. */
    @Test
    fun editFromAViewALinkOpenedOpensAnEditorOfItsOwn() {
        val app = show()
        insertSoup(app)
        composeRule.onNodeWithText("Linsensuppe").performClick()
        showsRecipeView()
        edit()
        nameField().performTextReplacement("Rote Linsensuppe")
        importSoupAgain()
        showsRecipeView()

        edit()

        eventually { composeRule.onAllNodes(nameHolding("Linsensuppe")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(absent("Rote Linsensuppe"))
        pressBack()
        showsRecipeView()
        pressBack()
        shows("Rote Linsensuppe")
    }

    /** Task 2.2 of no-equal-keys: saving the upper of two editors closes only that one. */
    @Test
    fun savingTheUpperOfTwoEditorsClosesOnlyThatOne() {
        val app = show()
        insertSoup(app)
        composeRule.onNodeWithText("Linsensuppe").performClick()
        showsRecipeView()
        edit()
        nameField().performTextReplacement("Rote Linsensuppe")
        importSoupAgain()
        showsRecipeView()
        edit()
        eventually { composeRule.onAllNodes(nameHolding("Linsensuppe")).fetchSemanticsNodes().isNotEmpty() }

        nameField().performTextReplacement("Gelbe Linsensuppe")
        composeRule.onNodeWithText("Save").performClick()

        showsRecipeView()
        pressBack()
        shows("Rote Linsensuppe")
        assertTrue(composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
    }

    private fun insertSoup(app: TestApp) {
        app.insert(
            """{"name":"Linsensuppe","recipeIngredient":["200 g rote Linsen"],"recipeInstructions":["Kochen."]}""",
            remoteId = "77",
        )
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("77"))
        shows("Linsensuppe")
    }

    /** Shares the page of `Linsensuppe` again; Cookbook's import leads to the recipe stored as 77. */
    private fun importSoupAgain() {
        link = AppLink.ImportLink(pageUrl)
        shows("Kombu found no recipe on this page.")
        composeRule.onNodeWithText("Import with Cookbook").performClick()
    }

    private fun edit() = composeRule.onNode(hasContentDescription("Edit") or hasText("Edit")).performClick()

    /** The name field of the editor, holding [value]. */
    private fun nameHolding(value: String): SemanticsMatcher = hasSetTextAction() and hasText("Name") and hasText(value)

    private fun nameField() = composeRule.onNode(hasSetTextAction() and hasText("Name"))

    /** The recipe view, recognised by its labelled "Cook" button, without cooking mode above it. */
    private fun showsRecipeView() {
        eventually {
            composeRule.onAllNodes(hasContentDescription("Cook")).fetchSemanticsNodes().isNotEmpty() &&
                absent("Start cooking")
        }
    }

    private companion object {
        const val TRANSITION_FRAMES = 5
        const val READ_MILLIS = 500L
        const val TIMEOUT = 5_000L
        const val POLL_MILLIS = 20L
        const val RECIPE_PAGE = """<html><head><script type="application/ld+json">
            {"@type": "Recipe", "name": "Linsensuppe",
             "recipeIngredient": ["200 g rote Linsen", "1 Zwiebel", "2 Karotten", "1 l Gemüsebrühe", "1 TL Kreuzkümmel"],
             "recipeInstructions": ["Würfeln.", "Kochen.", "Abschmecken."]}
            </script></head></html>"""
    }
}
