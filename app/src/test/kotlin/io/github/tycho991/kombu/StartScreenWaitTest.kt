package io.github.tycho991.kombu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long the start screen waits for its animation (spec app-icon, "The animation on a cold start"). */
class StartScreenWaitTest {
    /** A wall-clock time, as core-splashscreen reports the animation's start. */
    private val started = 1_798_000_000_000L

    private fun wait(coldStart: Boolean = true, animated: Boolean = true, start: Long = started, now: Long) =
        startScreenWait(coldStart, animated, start, START_ANIMATION_MILLIS, now)

    @Test
    fun aColdStartReadyEarlyWaitsForTheRestOfTheAnimation() {
        assertEquals(400L, wait(now = started + 600))
    }

    @Test
    fun aColdStartReadyLateDoesNotWait() {
        assertEquals(0L, wait(now = started + 1_500))
    }

    @Test
    fun aStartWhileTheProcessRunsDoesNotWait() {
        assertEquals(0L, wait(coldStart = false, now = started + 200))
    }

    @Test
    fun aStartWithoutAnimationDoesNotWait() {
        assertEquals(0L, wait(animated = false, now = started + 200))
    }

    @Test
    fun anUnknownStartOfTheAnimationDoesNotWait() {
        assertEquals(0L, wait(start = 0, now = started + 200))
    }

    @Test
    fun theWaitIsNeverLongerThanTheAnimation() {
        assertEquals(START_ANIMATION_MILLIS, wait(now = started - 5_000))
    }

    @Test
    fun onlyTheFirstActivityOfAProcessStartedForItIsAColdStart() {
        val launched = ProcessStarts(startedForLaunch = true)

        assertTrue(launched.coldStart())
        assertFalse(launched.coldStart())
    }

    @Test
    fun aProcessStartedForAWorkerHasNoColdStart() {
        val background = ProcessStarts(startedForLaunch = false)

        assertFalse(background.coldStart())
        assertFalse(background.coldStart())
    }
}
