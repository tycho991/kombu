package io.github.tycho991.kombu.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.account.LogoutResult
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The entry point follows the account state (spec nextcloud-account), and the signed-in screens form a back stack
 * with the recipe list as its root (task 4.1, design D1 of recipe-browse-edit).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class KombuAppTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val status = MutableStateFlow(SyncStatus(lastSuccessAt = 1_000L))
    private var back: OnBackPressedDispatcher? = null

    private fun show(accounts: FakeAccountService, restoration: StateRestorationTester? = null): TestApp {
        val testApp = apps.create(accounts, status)
        val content = @androidx.compose.runtime.Composable {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(testApp.dependencies) }
        }
        if (restoration == null) composeRule.setContent(content) else restoration.setContent(content)
        return testApp
    }

    private fun pressBack() {
        composeRule.runOnUiThread { checkNotNull(back).onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun shows(text: String) {
        waitFor(text)
        // "Recipes" is both the list's title and the navigation bar's label (design D1 of shopping-list).
        composeRule.onAllNodesWithText(text).onFirst().assertIsDisplayed()
    }

    private fun waitFor(text: String, substring: Boolean = false) = composeRule.waitUntil {
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    /** Opens the settings from the area menu of the open area (spec app-settings, "Settings from every area"). */
    private fun openSettings() {
        composeRule.waitUntil {
            composeRule.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNode(hasText("Settings") and hasAnyAncestor(isPopup())).performClick()
    }

    private fun light(summary: String) = hasContentDescription("Sync: $summary. Show details.")

    /** Taps the status light once it shows [summary], which the list reads from the database. */
    private fun openSyncStatus(summary: String = "All synced") {
        composeRule.waitUntil { composeRule.onAllNodes(light(summary)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(light(summary)).performClick()
        composeRule.waitForIdle()
    }

    private fun openSignInAgainFromTheLight() {
        openSyncStatus("Sign in again to keep syncing")
        composeRule.onNodeWithText("Sign in again").performClick()
    }

    @Test
    fun showsTheLoginScreenWhenSignedOut() {
        show(FakeAccountService())

        shows("Nextcloud address")
    }

    @Test
    fun theRecipeListIsTheRootWhenSignedIn() {
        show(FakeAccountService(signedIn = testCredentials))

        shows("Recipes")
        assertFalse("back leaves the app at the root", checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun opensTheSettingsFromEveryAreaAndReturnsToIt() {
        show(FakeAccountService(signedIn = testCredentials))

        listOf("Recipes", "Plan", "Shopping", "Household").forEach { area ->
            val item = hasText(area) and isSelectable()
            val barShown = { composeRule.onAllNodes(item).fetchSemanticsNodes().isNotEmpty() }
            composeRule.waitUntil(condition = barShown)
            composeRule.onNode(item).performClick()
            composeRule.waitForIdle()

            openSettings()
            shows("https://cloud.example.com")
            composeRule.onNode(item).assertDoesNotExist()
            pressBack()

            composeRule.waitUntil(condition = barShown)
            composeRule.onNode(item).assertIsSelected()
        }
    }

    @Test
    fun opensTheSettingsAndReturns() {
        show(FakeAccountService(signedIn = testCredentials))

        openSettings()
        shows("https://cloud.example.com")
        composeRule.onNodeWithText("Back").performClick()
        shows("Recipes")

        openSettings()
        shows("https://cloud.example.com")
        pressBack()
        shows("Recipes")
    }

    @Test
    fun theStatusLightOpensTheSheetWithoutANewScreen() {
        show(FakeAccountService(signedIn = testCredentials))

        openSyncStatus()

        shows("Sync now")
        shows("0 recipes on this device")
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun theBackStackSurvivesRecreation() {
        val restoration = StateRestorationTester(composeRule)
        show(FakeAccountService(signedIn = testCredentials), restoration)
        openSettings()
        shows("Sign out")

        restoration.emulateSavedInstanceStateRestore()

        shows("Sign out")
        pressBack()
        shows("Recipes")
    }

    @Test
    fun onlineLogoutReturnsToTheLoginScreen() {
        show(FakeAccountService(signedIn = testCredentials))

        logout()

        shows("Nextcloud address")
        composeRule.onNodeWithText("app password is still listed", substring = true).assertDoesNotExist()
    }

    @Test
    fun signingOutClearsTheBackStack() {
        val accounts = FakeAccountService(signedIn = testCredentials)
        show(accounts)

        logout()
        shows("Nextcloud address")
        composeRule.runOnUiThread { accounts.accountState.value = testCredentials }

        waitFor("Recipes")
        composeRule.onNodeWithText("https://cloud.example.com").assertDoesNotExist()
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun offlineLogoutShowsTheNotice() {
        show(FakeAccountService(signedIn = testCredentials).apply { logoutResult = LogoutResult.LOCAL_ONLY })

        logout()

        composeRule.onNodeWithText("app password is still listed", substring = true).assertIsDisplayed()
    }

    private fun logout() {
        openSettings()
        composeRule.onNodeWithText("Sign out").performClick()
        composeRule.onAllNodesWithText("Sign out")[1].performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun syncNowStartsASync() {
        val testApp = show(FakeAccountService(signedIn = testCredentials))

        openSyncStatus()
        composeRule.onNodeWithText("Sync now").performClick()

        assertEquals(listOf("syncNow"), testApp.sync.calls)
    }

    @Test
    fun signingInAgainToTheSameAccountReturnsToTheList() {
        val accounts = FakeAccountService(signedIn = testCredentials)
        status.value = SyncStatus(recipeCount = 3, problem = SyncProblem.CredentialsRejected)
        show(accounts)

        openSignInAgainFromTheLight()
        shows("Nextcloud address")
        shows("https://cloud.example.com")
        composeRule.onAllNodesWithText("Sign in")[1].performClick()
        composeRule.waitUntil { accounts.reauthenticatedSessions.isNotEmpty() }
        status.value = SyncStatus(recipeCount = 3)
        accounts.completion.complete(NextcloudResult.Success(testCredentials.copy(appPassword = "new")))

        shows("Recipes")
        composeRule.waitUntil { composeRule.onAllNodes(light("All synced")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(emptyList<String>(), accounts.completedSessions.map { it.token })
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    /**
     * Review of navigation-guards: a sign-in that ends while a shared link slides in on top still closes its screen, so
     * back from the link import returns to the list. Robolectric cannot replay the same-frame race in which the end is
     * used up during the transition; this test covers the path, the race was checked by reasoning (design D2).
     */
    @Test
    fun signingInAgainClosesAlsoBelowAScreenFromOutside() {
        val accounts = FakeAccountService(signedIn = testCredentials)
        status.value = SyncStatus(problem = SyncProblem.CredentialsRejected)
        val link = mutableStateOf<AppLink?>(null)
        val testApp = apps.create(accounts, status)
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(testApp.dependencies, link = link.value, onLinkHandled = { link.value = null }) }
        }
        openSignInAgainFromTheLight()
        shows("Nextcloud address")
        composeRule.onAllNodesWithText("Sign in")[1].performClick()
        composeRule.waitUntil { accounts.reauthenticatedSessions.isNotEmpty() }

        // The sign-in ends while the link import slides in, as when the user shares a link from the browser.
        composeRule.mainClock.autoAdvance = false
        link.value = AppLink.ImportLink("https://example.org/soup")
        composeRule.mainClock.advanceTimeByFrame()
        accounts.completion.complete(NextcloudResult.Success(testCredentials.copy(appPassword = "new")))
        repeat(TRANSITION_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        pressBack()

        shows("Recipes")
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    @Test
    fun signingInAgainWithAnotherAccountExplainsIt() {
        val accounts = FakeAccountService(signedIn = testCredentials)
        status.value = SyncStatus(problem = SyncProblem.CredentialsRejected)
        show(accounts)

        openSignInAgainFromTheLight()
        composeRule.onAllNodesWithText("Sign in")[1].performClick()
        composeRule.waitUntil { accounts.reauthenticatedSessions.isNotEmpty() }
        accounts.completion.complete(NextcloudResult.Failure(NextcloudError.DifferentAccount))

        waitFor("different account", substring = true)
        assertEquals(testCredentials, accounts.accountState.value)
    }

    @Test
    fun signingInAgainCanBeCancelled() {
        status.value = SyncStatus(problem = SyncProblem.CredentialsRejected)
        show(FakeAccountService(signedIn = testCredentials))

        openSignInAgainFromTheLight()
        shows("Nextcloud address")
        pressBack()

        shows("Recipes")
        composeRule.onNode(light("Sign in again to keep syncing")).assertIsDisplayed()
        assertFalse(checkNotNull(back).hasEnabledCallbacks())
    }

    private companion object {
        /** Enough frames of the test clock for a screen transition to run part of the way. */
        const val TRANSITION_FRAMES = 5
    }
}
