package io.github.tycho991.kombu.ui

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import java.time.Duration

private const val STEP_MILLIS = 20L

/**
 * Checks [condition] again and again over a window of [millis], so that work the last action started has had its
 * chance to run before the test concludes that nothing happened. Each step moves the compose clock and Robolectric's
 * clock on, so that delays in composition effects and delayed work on the main looper fall due, and also lets real
 * time pass for work on other threads.
 */
fun ComposeTestRule.assertHoldsFor(what: String, millis: Long = 500, condition: () -> Boolean) {
    var waited = 0L
    while (true) {
        waitForIdle()
        assertTrue("No longer true: $what", condition())
        if (waited >= millis) return
        mainClock.advanceTimeBy(STEP_MILLIS, ignoreFrameDuration = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MILLIS))
        Thread.sleep(STEP_MILLIS)
        waited += STEP_MILLIS
    }
}
