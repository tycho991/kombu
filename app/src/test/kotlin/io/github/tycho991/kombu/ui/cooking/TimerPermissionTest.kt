package io.github.tycho991.kombu.ui.cooking

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/** Task 4.4 of cooking-mode: spec "Notification permission for timers", design D5. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h2000dp")
class TimerPermissionTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app: TestApp by lazy { apps.create() }
    private val alarm = object : InAppAlarm {
        var ringing = false

        override fun start() {
            ringing = true
        }

        override fun stop() {
            ringing = false
        }
    }

    private fun show(locale: Locale = Locale.ENGLISH) {
        val localId = app.insert("""{"name":"Ei","recipeInstructions":["Das Ei 5 Minuten kochen."]}""").localId
        val cooking = CookingViewModel(localId, null, 1, app.recipes, app.timers, SavedStateHandle(), locale)
        composeRule.setContent { KombuTheme { CookingRoute(viewModel = cooking, onClose = {}, alarm = alarm) } }
    }

    private fun waitFor(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun startTimer(label: String = "Start timer: 5 Minuten") {
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasClickAction() and hasContentDescription(label)).performClick()
    }

    /** Waits for [condition] and lets the main looper run in between, which `waitUntil` does not do for it. */
    private fun waitUntilIdle(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within $TIMEOUT ms" }
            Thread.sleep(POLL_MILLIS)
            composeRule.waitForIdle()
        }
    }

    private val requested
        get() = shadowOf(composeRule.activity).lastRequestedPermission?.requestedPermissions?.toList()

    @Test
    @Config(qualifiers = "+en")
    fun withThePermissionNothingIsAskedAndNoHintIsShown() {
        show()

        startTimer()

        waitFor("05:00")
        assertNull(requested)
        composeRule.onNodeWithText("timers ring only while", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+en")
    fun withoutItTheFirstTimerAsksAndTheHintExplainsTheLimit() {
        app.timerSystem.canNotify = false
        show()

        startTimer()

        waitFor("05:00")
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), requested)
        composeRule.onNodeWithText(
            "Kombu may not show notifications, so timers ring only while cooking mode is open.",
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun withoutItAnEndedTimerRingsInTheAppUntilDismissed() {
        app.timerSystem.canNotify = false
        show()
        startTimer()
        waitFor("05:00")
        assertFalse(alarm.ringing)
        val timer = runBlocking { app.timers.timers.first { it.isNotEmpty() } }.single()

        runBlocking { app.timers.ring(timer.id) }
        waitFor("Time's up")
        waitUntilIdle { alarm.ringing }

        composeRule.onNodeWithText("Dismiss").performClick()
        waitUntilIdle { !alarm.ringing }
    }

    @Test
    @Config(qualifiers = "+en")
    fun withThePermissionTheNotificationRingsNotTheApp() {
        show()
        startTimer()
        waitFor("05:00")
        val timer = runBlocking { app.timers.timers.first { it.isNotEmpty() } }.single()

        runBlocking { app.timers.ring(timer.id) }
        waitFor("Time's up")

        assertFalse(alarm.ringing)
        assertEquals("alarm", app.timerSystem.shown[timer.id])
    }

    @Test
    @Config(qualifiers = "+de")
    fun withoutExactAlarmsTheHintSaysTimersMayRingLate() {
        app.timerSystem.exactAlarms = false
        show(Locale.GERMAN)

        startTimer("Timer starten: 5 Minuten")

        waitFor("Exakte Alarme sind aus, darum können Timer verspätet klingeln.")
        assertTrue(app.timerSystem.scheduled.isNotEmpty())
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val POLL_MILLIS = 50L
    }
}
