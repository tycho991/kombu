package io.github.tycho991.kombu.ui

import android.os.Looper
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.ui.theme.KombuTheme
import io.github.tycho991.kombu.update.AppUpdates
import io.github.tycho991.kombu.update.ReadyUpdate
import io.github.tycho991.kombu.update.appUpdates
import io.github.tycho991.kombu.update.updatePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Task 6.1 of app-updates: the message after an update, once, and not after a first install. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class UpdateMessageTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val directory: File = Files.createTempDirectory("message").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = updatePreferences(directory, scope)

    @After
    fun close() {
        scope.cancel()
        directory.deleteRecursively()
    }

    private fun start(updates: AppUpdates) {
        val app = apps.create()
        val dependencies = with(app) {
            KombuDependencies(
                accounts, recipes, browse, sync, timers, tasks, taskLists, shopping, meals, planCalendars, chores,
                choreLists,
                sharing,
                clock = { now },
                links = FakeLinkImports(),
                updates = updates,
            )
        }
        composeRule.setContent { KombuTheme { KombuApp(dependencies) } }
    }

    private fun shown(text: String): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met" }
            Thread.sleep(20)
            composeRule.waitForIdle()
        }
    }

    /**
     * Uses the store off the main thread and lets the app's main-thread work run meanwhile, with a time limit. The
     * app writes from a composition effect, and DataStore runs a write's transform on its caller's dispatcher:
     * blocking that dispatcher while such a write holds the store's lock would never end.
     */
    private fun <T> read(block: suspend () -> T): T {
        val result = scope.async { block() }
        val deadline = System.currentTimeMillis() + 5_000
        while (!result.isCompleted) {
            check(System.currentTimeMillis() < deadline) { "The store did not answer" }
            // Effects run on the compose rule's test dispatcher, other main-thread work on the main looper.
            composeRule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return runBlocking { result.await() }
    }

    @Test
    fun `after an update the new version is named`() {
        read { preferences.takeVersionChange("0.2.0") }
        start(appUpdates(ApplicationProvider.getApplicationContext(), preferences, versionName = "0.3.0"))

        eventually { shown("Kombu was updated to 0.3.0.") }
        assertEquals("0.3.0", read { preferences.lastRun.first() })

        // It stays until dismissed or after a long while, not for the short time that the start screen may cover.
        composeRule.mainClock.advanceTimeBy(SHORT_SNACKBAR_MILLIS)
        eventually { shown("Kombu was updated to 0.3.0.") }
        composeRule.onNodeWithText("OK").performClick()
        eventually { !shown("Kombu was updated to 0.3.0.") }
    }

    /**
     * The message sits above the area's bottom field, not on it (found on the Pixel in the device check of
     * unified-input-bar: the app's host covered the recipe search).
     */
    @Test
    fun `the message leaves the bottom field free`() {
        read { preferences.takeVersionChange("0.2.0") }
        start(appUpdates(ApplicationProvider.getApplicationContext(), preferences, versionName = "0.3.0"))

        eventually { shown("Kombu was updated to 0.3.0.") }
        val message = composeRule.onNode(hasText("Kombu was updated to 0.3.0.")).getBoundsInRoot()
        val field = composeRule.onNode(hasSetTextAction()).getBoundsInRoot()
        assertTrue("message $message over field $field", message.bottom <= field.top)
    }

    /**
     * The area's own messages do not wait behind the app's: the update message has an action and lasts long, and an
     * offer to undo queued behind it would come too late (review of the device check fixes).
     */
    @Test
    fun `the area's messages do not wait for it`() {
        read { preferences.takeVersionChange("0.2.0") }
        start(appUpdates(ApplicationProvider.getApplicationContext(), preferences, versionName = "0.3.0"))
        eventually { shown("Kombu was updated to 0.3.0.") }

        composeRule.onNodeWithContentDescription("Voice input").performClick()

        eventually { shown("Voice input: coming soon") }
        assertTrue(shown("Kombu was updated to 0.3.0."))
    }

    @Test
    fun `no message on a first install`() {
        start(appUpdates(ApplicationProvider.getApplicationContext(), preferences, versionName = "0.3.0"))

        // Read without writing: the app itself has to store the running version.
        eventually { read { preferences.lastRun.first() } == "0.3.0" }
        // The message would follow the write: look for it a while longer.
        composeRule.assertHoldsFor("no update message on a first install") { !shown("Kombu was updated to 0.3.0.") }
    }

    @Test
    fun `a ready update that is not newer is cleaned up at start`() {
        val apk = File(directory, "kombu-0.3.0.apk").apply { writeText("apk") }
        read { preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0), apk)) }

        start(appUpdates(ApplicationProvider.getApplicationContext(), preferences, versionName = "0.3.0"))

        // The entry is forgotten first, then the file is deleted.
        eventually { read { preferences.ready.first() } == null && !apk.exists() }
        // Then the running version is stored; wait for it, so that the test does not delete the store mid-write.
        eventually { read { preferences.lastRun.first() } == "0.3.0" }
    }

    private companion object {
        /** A little longer than a short snackbar's 4 s. */
        const val SHORT_SNACKBAR_MILLIS = 5_000L
    }
}
