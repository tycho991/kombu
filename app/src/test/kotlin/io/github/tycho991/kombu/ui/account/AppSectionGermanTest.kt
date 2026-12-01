package io.github.tycho991.kombu.ui.account

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.ui.theme.KombuTheme
import io.github.tycho991.kombu.update.CheckOutcome
import io.github.tycho991.kombu.update.ManualCheck
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 6.2 of app-updates: the section "App" in German. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h1400dp")
class AppSectionGermanTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the section in German`() {
        composeRule.setContent {
            KombuTheme {
                AccountScreen(
                    server = "s",
                    loginName = "l",
                    onBack = {},
                    onLogout = {},
                    updates = AppUpdatesUiState(
                        "0.3.0-dev.2",
                        enabled = true,
                        waitingForStable = true,
                        canInstall = false,
                        ready = ReleaseVersion(0, 3, 0, 3),
                        manual = ManualCheck.Done(CheckOutcome.UpToDate),
                    ),
                )
            }
        }

        for (text in listOf(
            "Version 0.3.0-dev.2",
            "Kanal",
            "Stabil",
            "Version 0.3.0-dev.2 ist neuer als die letzte stabile Version. Kombu wartet auf die nächste.",
            "Automatische Updates",
            "Kombu darf noch keine Apps installieren und kann sich deshalb nicht selbst aktualisieren.",
            "Erlauben",
            "Version 0.3.0-dev.3 ist bereit.",
            "Jetzt installieren",
            "Nach Updates suchen",
            "Kombu ist aktuell.",
        )) {
            composeRule.onNodeWithText(text).performScrollTo()
        }
    }
}
