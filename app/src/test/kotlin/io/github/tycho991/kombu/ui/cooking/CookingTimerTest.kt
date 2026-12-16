package io.github.tycho991.kombu.ui.cooking

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

/** Task 4.3 of cooking-mode: timer buttons and the timer bar (spec "Timers from step text", "Running timers"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h2000dp")
class CookingTimerTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val app: TestApp by lazy { apps.create() }

    private val bread = """{"name":"Brot","recipeYield":1,"recipeIngredient":["500 g Mehl"],
        "recipeInstructions":["Die Zwiebeln 5 Minuten anbraten.","10–15 Min. köcheln lassen",
        "1 Stunde gehen lassen, dann 25 Minuten backen","Bei 180 Grad in den Ofen schieben",
        "eine halbe Stunde ruhen lassen"]}"""

    private fun show(step: Int, locale: Locale = Locale.ENGLISH) {
        val localId = app.insert(bread).localId
        val cooking = CookingViewModel(localId, null, step, app.recipes, app.timers, SavedStateHandle(), locale)
        composeRule.setContent { KombuTheme { CookingRoute(viewModel = cooking, onClose = {}) } }
    }

    private fun waitFor(text: String) = composeRule.waitUntil(TIMEOUT) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * Waits until the alarm of the timer [id] is set for [at]: the timers are stored before the alarm is set, so the
     * screen can show a timer before its alarm is there.
     */
    private fun awaitScheduled(id: String, at: Long) {
        composeRule.waitUntil(TIMEOUT) { app.timerSystem.scheduled[id] == at }
        assertEquals(at, app.timerSystem.scheduled[id])
    }

    private fun shows(vararg texts: String) = texts.forEach {
        waitFor(it)
        composeRule.onNodeWithText(it).assertIsDisplayed()
    }

    private fun timerButton(label: String) = composeRule.onNode(hasClickAction() and hasContentDescription(label))

    private fun goTo(step: Int) {
        composeRule.onNode(hasClickAction() and hasContentDescription("Step $step")).performClick()
        shows("Step $step of 5")
    }

    @Test
    @Config(qualifiers = "+en")
    fun everyDurationOfAStepGetsATimerButton() {
        show(step = 1)
        shows("Step 1 of 5")
        timerButton("Start timer: 5 Minuten").assertIsDisplayed()

        goTo(2)
        timerButton("Start timer: 10–15 Min.").assertIsDisplayed()
        goTo(3)
        timerButton("Start timer: 1 Stunde").assertIsDisplayed()
        timerButton("Start timer: 25 Minuten").assertIsDisplayed()
        goTo(4)
        composeRule.onNode(hasContentDescription("Start timer", substring = true)).assertDoesNotExist()
        goTo(5)
        timerButton("Start timer: eine halbe Stunde").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun aRangeStartsItsLowerBoundAndTwoTimersRunTogether() {
        show(step = 2)
        shows("Step 2 of 5")

        timerButton("Start timer: 10–15 Min.").performClick()
        shows("10:00", "Step 2 · 10–15 Min.")
        val first = runBlocking { app.timers.timers.first { it.isNotEmpty() } }.single()
        awaitScheduled(first.id, app.now + 10.minutes.inWholeMilliseconds)
        assertEquals(5.minutes.inWholeMilliseconds, first.extensionMillis)

        goTo(1)
        timerButton("Start timer: 5 Minuten").performClick()
        shows("05:00", "Step 1 · 5 Minuten", "10:00", "Step 2 · 10–15 Min.")
    }

    @Test
    @Config(qualifiers = "+en")
    fun anEndedTimerOffersDismissAndTheRestOfItsRange() {
        show(step = 2)
        shows("Step 2 of 5")
        timerButton("Start timer: 10–15 Min.").performClick()
        shows("10:00")
        val timer = runBlocking { app.timers.timers.first { it.isNotEmpty() } }.single()

        runBlocking { app.timers.ring(timer.id) }

        shows("Time's up", "Dismiss", "+1 min", "+5 min")
        composeRule.onNodeWithText("+5 min").performClick()
        shows("05:00")
        awaitScheduled(timer.id, app.now + 5.minutes.inWholeMilliseconds)
    }

    @Test
    @Config(qualifiers = "+en")
    fun pauseResumeAndCancelFromTheBar() {
        show(step = 1)
        shows("Step 1 of 5")
        timerButton("Start timer: 5 Minuten").performClick()
        shows("Pause")

        composeRule.onNodeWithText("Pause").performClick()
        shows("Resume")
        composeRule.onNodeWithText("Resume").performClick()
        shows("Pause")
        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.waitUntil(TIMEOUT) { composeRule.onAllNodesWithText("05:00").fetchSemanticsNodes().isEmpty() }
        composeRule.waitUntil(TIMEOUT) { app.timerSystem.scheduled.isEmpty() }
        assertEquals(emptyMap<String, Long>(), app.timerSystem.scheduled)
    }

    @Test
    @Config(qualifiers = "+de")
    fun timersInGerman() {
        show(step = 2, locale = Locale.GERMAN)
        shows("Schritt 2 von 5")

        timerButton("Timer starten: 10–15 Min.").performClick()
        shows("Schritt 2 · 10–15 Min.", "Pause", "+1 Min.", "Abbrechen")
        val timer = runBlocking { app.timers.timers.first { it.isNotEmpty() } }.single()
        runBlocking { app.timers.ring(timer.id) }
        shows("Zeit ist um", "Ausschalten", "+5 Min.")
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
