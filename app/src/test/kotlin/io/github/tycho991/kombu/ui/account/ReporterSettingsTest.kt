package io.github.tycho991.kombu.ui.account

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 5.2 of in-app-bug-reporter: the reporter switch and the GitHub sign-out in the section "App". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class ReporterSettingsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val actions = ReporterSettingsActions(
        onSwitch = { on -> events += "switch $on" },
        onSignOut = { events += "out" },
    )

    private fun show(reporter: ReporterSettingsState?) {
        composeRule.setContent {
            KombuTheme {
                AccountScreen(
                    server = "https://cloud.example.com",
                    loginName = "alex",
                    onBack = {},
                    onLogout = {},
                    updates = AppUpdatesUiState("0.2.0-dev.16", enabled = false),
                    reporter = reporter,
                    reporterActions = actions,
                )
            }
        }
    }

    private fun see(text: String) = composeRule.onNodeWithText(text).performScrollTo()

    @Test
    fun theSwitchIsOffByDefaultAndTurnsTheReporterOn() {
        show(ReporterSettingsState())

        see("Report bugs and wishes")
        composeRule.onNode(isToggleable()).performScrollTo().assertIsOff().performClick()

        assertEquals(listOf("switch true"), events)
        composeRule.onNodeWithText("Sign out of GitHub").assertDoesNotExist()
    }

    @Test
    fun anOnSwitchTurnsTheReporterOff() {
        show(ReporterSettingsState(on = true))

        composeRule.onNode(isToggleable()).performScrollTo().assertIsOn().performClick()

        assertEquals(listOf("switch false"), events)
    }

    @Test
    fun aBuildWithoutReportTargetShowsNoSwitch() {
        show(null)

        see("Version 0.2.0-dev.16")
        composeRule.onNodeWithText("Report bugs and wishes").assertDoesNotExist()
        composeRule.onNode(isToggleable()).assertDoesNotExist()
    }

    @Test
    fun whileSignedInTheLoginAndTheSignOutAreShown() {
        show(ReporterSettingsState(on = true, signedIn = true, login = "octo"))

        see("GitHub: octo")
        see("Sign out of GitHub").performClick()

        assertEquals(listOf("out"), events)
    }

    @Test
    fun aSignInWithoutKnownLoginSaysSignedIn() {
        show(ReporterSettingsState(signedIn = true))

        see("Signed in to GitHub")
    }

    @Test
    fun afterSigningOutTheRevokePageIsNamed() {
        show(ReporterSettingsState(on = true, signedOut = true))

        see(
            "Signed out of GitHub on this phone. To revoke Kombu's access on GitHub as well, open " +
                "https://github.com/settings/apps/authorizations.",
        )
        composeRule.onNodeWithText("Sign out of GitHub").assertDoesNotExist()
    }
}
