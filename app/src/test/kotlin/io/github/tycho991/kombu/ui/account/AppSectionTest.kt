package io.github.tycho991.kombu.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.ui.theme.KombuTheme
import io.github.tycho991.kombu.update.CheckFailure
import io.github.tycho991.kombu.update.CheckOutcome
import io.github.tycho991.kombu.update.ManualCheck
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 6.2 of app-updates: the account screen's section "App", in English. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class AppSectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val actions = AppUpdatesActions(
        onChoose = { events += "choose $it" },
        onAutomatic = { events += "automatic $it" },
        onCheck = { events += "check" },
        onInstall = { events += "install" },
        onAllow = { events += "allow" },
    )

    private fun show(state: AppUpdatesUiState) {
        composeRule.setContent {
            KombuTheme {
                AccountScreen(
                    server = "https://cloud.example.com",
                    loginName = "alex",
                    onBack = {},
                    onLogout = {},
                    updates = state,
                    updateActions = actions,
                )
            }
        }
    }

    private fun see(text: String) = composeRule.onNodeWithText(text).performScrollTo()

    @Test
    fun `a build without updater shows only the version`() {
        show(AppUpdatesUiState("0.0.0-dev", enabled = false))

        see("Version 0.0.0-dev")
        composeRule.onNodeWithText("Check for updates").assertDoesNotExist()
        composeRule.onNodeWithText("Channel").assertDoesNotExist()
    }

    @Test
    fun `channel, switch and check`() {
        show(AppUpdatesUiState("0.2.0", enabled = true))

        see("Version 0.2.0")
        see("Dev").performClick()
        see("Automatic updates").performClick()
        see("Check for updates").performClick()

        assertEquals(listOf("choose DEV", "automatic false", "check"), events)
        composeRule.onNodeWithText("Allow").assertDoesNotExist()
    }

    @Test
    fun `waiting for the next stable release`() {
        show(AppUpdatesUiState("0.3.0-dev.2", enabled = true, channel = ReleaseChannel.STABLE, waitingForStable = true))

        see("Version 0.3.0-dev.2 is newer than the latest stable release. Kombu waits for the next one.")
    }

    @Test
    fun `a ready update can be installed now`() {
        show(AppUpdatesUiState("0.2.0", enabled = true, ready = ReleaseVersion(0, 3, 0)))

        see("Version 0.3.0 is ready.")
        see("Install now").performClick()

        assertEquals(listOf("install"), events)
    }

    @Test
    fun `not allowed to install apps`() {
        show(AppUpdatesUiState("0.2.0", enabled = true, canInstall = false))

        see("Kombu may not install apps yet, so it cannot update itself.")
        see("Allow").performClick()

        assertEquals(listOf("allow"), events)
    }

    @Test
    fun `a running check`() {
        show(AppUpdatesUiState("0.2.0", enabled = true, manual = ManualCheck.Running))

        see("Checking for updates…")
        composeRule.onNodeWithText("Check for updates").assertIsNotEnabled()
    }

    @Test
    fun `check outcomes`() {
        val texts = listOf<Pair<CheckOutcome, String>>(
            CheckOutcome.UpToDate to "Kombu is up to date.",
            CheckOutcome.Failed(CheckFailure.NETWORK) to "The check failed: there is no network.",
            CheckOutcome.Failed(CheckFailure.LIMITED) to
                "The check failed: the release server asks to wait. Try again later.",
            CheckOutcome.Failed(CheckFailure.SERVER) to "The check failed: the release server did not answer properly.",
            CheckOutcome.Failed(
                CheckFailure.DAMAGED,
            ) to "The download was damaged. Kombu tries again at the next check.",
            CheckOutcome.Failed(CheckFailure.STORAGE) to
                "Kombu could not store the update on this phone. It tries again at the next check.",
        )
        var state by mutableStateOf(AppUpdatesUiState("0.2.0", enabled = true))
        composeRule.setContent {
            KombuTheme {
                AccountScreen(server = "s", loginName = "l", onBack = {}, onLogout = {}, updates = state)
            }
        }
        for ((outcome, text) in texts) {
            state = state.copy(manual = ManualCheck.Done(outcome))
            composeRule.waitForIdle()
            see(text)
        }
        state = state.copy(manual = ManualCheck.Done(CheckOutcome.Ready(ReleaseVersion(0, 3, 0))), installFailed = true)
        composeRule.waitForIdle()
        see("The update could not be handed to Android. Kombu tries again later.")
        state = state.copy(installFailed = false, installing = true)
        composeRule.waitForIdle()
        see("The update is being installed.")
    }
}
