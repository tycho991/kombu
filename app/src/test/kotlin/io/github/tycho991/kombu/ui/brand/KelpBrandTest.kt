package io.github.tycho991.kombu.ui.brand

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.account.AppSection
import io.github.tycho991.kombu.ui.account.AppUpdatesActions
import io.github.tycho991.kombu.ui.account.AppUpdatesUiState
import io.github.tycho991.kombu.ui.login.LoginActions
import io.github.tycho991.kombu.ui.login.LoginScreen
import io.github.tycho991.kombu.ui.login.LoginUiState
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The motif and the wordmark on the login screen and in the app section (spec app-icon). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class KelpBrandTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** The app name a screen reader reads for the wordmark; debug builds have their own. */
    private val appName = ApplicationProvider.getApplicationContext<Context>().getString(R.string.app_name)

    /** The motif, then the wordmark below it, read as the app name (spec "Wordmark", "Login", "Screen reader"). */
    private fun assertMotifAboveWordmark() {
        val motif = composeRule.onNodeWithTag(KELP_MOTIF_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val wordmark = composeRule.onNodeWithContentDescription(appName).getUnclippedBoundsInRoot()

        assertTrue(wordmark.top >= motif.bottom)
    }

    @Test
    fun theLoginScreenShowsTheMotifAndTheWordmarkAboveTheForm() {
        composeRule.setContent {
            KombuTheme { LoginScreen(LoginUiState(), offlineLogoutNotice = false, actions = LoginActions()) }
        }

        assertMotifAboveWordmark()
        val wordmark = composeRule.onNodeWithContentDescription(appName).getUnclippedBoundsInRoot()
        val field = composeRule.onNodeWithText("Nextcloud address").getUnclippedBoundsInRoot()
        assertTrue(wordmark.bottom <= field.top)
    }

    @Test
    fun theAppSectionShowsTheMotifAndTheWordmark() {
        composeRule.setContent {
            KombuTheme {
                AppSection(
                    AppUpdatesUiState(versionName = "1.0"),
                    AppUpdatesActions(),
                )
            }
        }

        assertMotifAboveWordmark()
    }

    @Test
    fun theWordmarkIsDeepGreenOnLightAndLightGreenOnDarkSurfaces() {
        assertEquals(Color(KelpGeometry.DEEP_GREEN), wordmarkTint(Color.White))
        assertEquals(Color(KelpGeometry.LIGHT_GREEN), wordmarkTint(Color(0xFF141218)))
    }
}
