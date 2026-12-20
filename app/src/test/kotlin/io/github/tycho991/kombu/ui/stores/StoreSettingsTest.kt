package io.github.tycho991.kombu.ui.stores

import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.GridCell
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Task 5.1 of store-detection: the specs "Turning store detection on", "Without precise location", "Turning store
 * detection off" and "OpenStreetMap server", with the permissions granted, approximate or denied.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class StoreSettingsTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var app: TestApp
    private var asked = 0

    /** What the user grants when Android asks. */
    private var grant: List<String> = listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun show(prepare: TestApp.() -> Unit = {}) {
        app = apps.create(withStores = true)
        app.prepare()
        val ask = AskLocation { onDone ->
            asked++
            shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(*grant.toTypedArray())
            onDone()
        }
        composeRule.setContent {
            KombuTheme { CompositionLocalProvider(LocalAskLocation provides ask) { StoreSettingsSection(app.stores) } }
        }
        waitFor("Store detection")
    }

    private fun settings() = runBlocking { app.storePreferences.settings.first() }

    private fun shown(text: String, substring: Boolean = false): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(text: String, substring: Boolean = false) =
        composeRule.waitUntil(5_000) { shown(text, substring) }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(5_000) {
        composeRule.waitForIdle()
        condition()
    }

    // Turning store detection on

    @Test
    fun turningItOnAsksForTheAgreementThenForTheLocation() {
        show()
        assertFalse(settings().enabled)

        composeRule.onNodeWithText("Store detection").performClick()
        waitFor("overpass-api.de", substring = true)
        assertEquals(0, asked)
        composeRule.onNodeWithText("Agree").performClick()

        waitUntil { settings().enabled }
        assertEquals(1, asked)
        assertTrue(settings().agreed)
        assertFalse(shown("only with precise location", substring = true))
    }

    @Test
    fun cancellingTheAgreementLeavesItOffAndAsksNothing() {
        show()

        composeRule.onNodeWithText("Store detection").performClick()
        waitFor("Cancel")
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        assertFalse(settings().enabled)
        assertFalse(settings().agreed)
        assertEquals(0, asked)
    }

    // Without precise location

    @Test
    fun onlyApproximateLocationKeepsItOnWithAHint() {
        grant = listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        show()

        composeRule.onNodeWithText("Store detection").performClick()
        waitFor("Agree")
        composeRule.onNodeWithText("Agree").performClick()

        waitUntil { settings().enabled }
        waitFor("Kombu detects a store only with precise location. You can still choose a store in the shopping list.")
    }

    @Test
    fun deniedLocationKeepsItOnWithAHint() {
        grant = emptyList()
        show()

        composeRule.onNodeWithText("Store detection").performClick()
        waitFor("Agree")
        composeRule.onNodeWithText("Agree").performClick()

        waitUntil { settings().enabled }
        waitFor("Location is not allowed", substring = true)
    }

    @Test
    fun turningItOnAgainAsksOnlyForTheLocation() {
        show {
            runBlocking {
                storePreferences.agree("overpass-api.de")
                storePreferences.setEnabled(false)
            }
        }

        composeRule.onNodeWithText("Store detection").performClick()

        waitUntil { settings().enabled }
        assertFalse(shown("Agree"))
        assertEquals(1, asked)
    }

    // Turning store detection off

    @Test
    fun turningItOffKeepsTheLinksAndDeletesTheKeptShops() {
        val kept = "https://overpass-api.de/api/interpreter" to GridCell.of(GeoPoint(52.52, 13.405))
        show {
            runBlocking {
                storePreferences.agree("overpass-api.de")
                storePreferences.setEnabled(true)
                val list = taskLists.choose(lists.add("wochen", "Wocheneinkauf"))
                storeLinks.link(list.localId, StoreMark("way/456", "Markt am Platz", null, 52.52, 13.405), 60)
            }
        }
        app.shopBlocks.blocks[kept] = emptyList()
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        waitUntil { shown("Store detection") }

        composeRule.onNodeWithText("Store detection").performClick()

        waitUntil { !settings().enabled }
        waitUntil { app.shopBlocks.blocks.isEmpty() }
        assertEquals(1, runBlocking { app.storeLinks.linkedStores().first() }.size)
        app.location.fix = io.github.tycho991.kombu.stores.Fix(52.52, 13.405, 10.0)
        runBlocking { app.stores.detector.detect(arrival = true) }
        assertEquals(0, app.location.reads)
    }

    // OpenStreetMap server

    @Test
    fun anOwnServerIsUsedAfterTheAgreement() {
        show {
            runBlocking {
                storePreferences.agree("overpass-api.de")
                storePreferences.setEnabled(true)
            }
        }
        waitFor("https://overpass-api.de/api/interpreter")

        composeRule.onNode(hasSetTextAction()).performTextReplacement("https://overpass.example.org/api/interpreter")
        composeRule.onNodeWithText("Use this server").performClick()
        waitFor("Agree")
        assertTrue(shown("server overpass.example.org", substring = true))
        assertFalse(settings().agreed)
        composeRule.onNodeWithText("Agree").performClick()

        waitUntil { settings().agreed }
        assertEquals("https://overpass.example.org/api/interpreter", settings().endpoint)
        assertEquals("overpass.example.org", settings().agreedHost)
    }

    @Test
    fun decliningTheNewServerTurnsDetectionOff() {
        show {
            runBlocking {
                storePreferences.agree("overpass-api.de")
                storePreferences.setEnabled(true)
            }
        }
        waitFor("https://overpass-api.de/api/interpreter")

        composeRule.onNode(hasSetTextAction()).performTextReplacement("https://overpass.example.org/api/interpreter")
        composeRule.onNodeWithText("Use this server").performClick()
        waitFor("Cancel")
        composeRule.onNodeWithText("Cancel").performClick()

        waitUntil { !settings().enabled }
        assertFalse(settings().agreed)
    }

    /** Task 7.9: the question follows from the stored state, so one left open comes back with the settings. */
    @Test
    fun anUnansweredNewServerIsAskedForAgain() {
        show {
            runBlocking {
                storePreferences.agree("overpass-api.de")
                storePreferences.setEnabled(true)
                storePreferences.setEndpoint("https://overpass.example.org/api/interpreter")
            }
        }

        waitFor("server overpass.example.org", substring = true)
        composeRule.onNodeWithText("Cancel").performClick()

        waitUntil { !settings().enabled }
        assertFalse(shown("server overpass.example.org", substring = true))
    }

    @Test
    fun anAddressWithoutHttpsIsRefused() {
        show()
        waitFor("https://overpass-api.de/api/interpreter")

        composeRule.onNode(hasSetTextAction()).performTextReplacement("http://overpass.example.org/api/interpreter")
        composeRule.onNodeWithText("Use this server").performClick()

        waitFor("The address must start with https://")
        assertEquals("https://overpass-api.de/api/interpreter", settings().endpoint)
    }
}
