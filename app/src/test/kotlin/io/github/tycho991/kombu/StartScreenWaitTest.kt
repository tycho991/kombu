package io.github.tycho991.kombu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long the start screen waits for its animation (spec app-icon, "The animation on a cold start"). */
class StartScreenWaitTest {
    @Test
    fun aColdStartReadyEarlyWaitsForTheRestOfTheAnimation() {
        assertEquals(
            400L,
            startScreenWait(coldStart = true, animated = true, animationEndMillis = 1_000, nowMillis = 600),
        )
    }

    @Test
    fun aColdStartReadyLateDoesNotWait() {
        assertEquals(
            0L,
            startScreenWait(coldStart = true, animated = true, animationEndMillis = 1_000, nowMillis = 1_500),
        )
    }

    @Test
    fun aStartWhileTheProcessRunsDoesNotWait() {
        assertEquals(
            0L,
            startScreenWait(coldStart = false, animated = true, animationEndMillis = 1_000, nowMillis = 200),
        )
    }

    @Test
    fun aStartWithoutAnimationDoesNotWait() {
        assertEquals(
            0L,
            startScreenWait(coldStart = true, animated = false, animationEndMillis = 1_000, nowMillis = 200),
        )
    }

    @Test
    fun theWaitIsNeverLongerThanTheAnimation() {
        assertEquals(
            START_ANIMATION_MILLIS,
            startScreenWait(coldStart = true, animated = true, animationEndMillis = 9_000, nowMillis = 0),
        )
    }

    @Test
    fun onlyTheFirstActivityOfAProcessIsAColdStart() {
        val starts = ProcessStarts()

        assertTrue(starts.firstActivity())
        assertFalse(starts.firstActivity())
        assertFalse(starts.firstActivity())
    }
}
