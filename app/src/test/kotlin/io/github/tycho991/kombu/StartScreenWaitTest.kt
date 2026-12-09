package io.github.tycho991.kombu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long the start screen waits for its animation (spec app-icon, "The animation on a cold start"). */
class StartScreenWaitTest {
    /** A wall-clock time, as core-splashscreen reports the animation's start. */
    private val started = 1_798_000_000_000L

    private fun wait(
        coldStart: Boolean = true,
        animated: Boolean = true,
        start: Long = started,
        now: Long,
        scale: Float = 1f,
    ) = startScreenWait(coldStart, animated, start, START_ANIMATION_MILLIS, now, scale)

    @Test
    fun aColdStartReadyEarlyWaitsForTheRestOfTheAnimation() {
        assertEquals(900L, wait(now = started + 600))
    }

    @Test
    fun aColdStartReadyLateDoesNotWait() {
        assertEquals(0L, wait(now = started + 2_000))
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
    fun aDurationOfZeroMeansTheLengthOfTheAnimatedIcon() {
        assertEquals(900L, startScreenWait(true, true, started, animationDurationMillis = 0, nowMillis = started + 600))
    }

    @Test
    fun aFasterAnimationSpeedShortensTheWait() {
        assertEquals(150L, wait(now = started + 600, scale = 0.5f))
    }

    @Test
    fun aSlowerAnimationSpeedLengthensTheWaitAndItsLimit() {
        assertEquals(2_400L, wait(now = started + 600, scale = 2f))
        assertEquals(3_000L, wait(now = started - 5_000, scale = 2f))
    }

    @Test
    fun removedAnimationsDoNotWait() {
        assertEquals(0L, wait(now = started + 200, scale = 0f))
    }

    @Test
    fun theFirstActivitySoonAfterTheProcessStartedIsAColdStart() {
        val starts = ProcessStarts()

        assertTrue(starts.coldStart(nowMillis = 10_800, processStartMillis = 10_000))
        assertFalse(starts.coldStart(nowMillis = 11_000, processStartMillis = 10_000))
    }

    @Test
    fun aProcessStartedEarlierForAWorkerHasNoColdStart() {
        val starts = ProcessStarts()

        assertFalse(starts.coldStart(nowMillis = 600_000, processStartMillis = 10_000))
    }

    @Test
    fun anActivityAfterAReceiverOrWorkerIsNoColdStart() {
        val starts = ProcessStarts()
        starts.ranInBackground()

        assertFalse(starts.coldStart(nowMillis = 10_800, processStartMillis = 10_000))
    }

    @Test
    fun aReceiverAfterTheFirstActivityChangesNothing() {
        val starts = ProcessStarts()

        assertTrue(starts.coldStart(nowMillis = 10_800, processStartMillis = 10_000))
        starts.ranInBackground()
        assertTrue(starts.activityFirst)
        assertFalse(starts.coldStart(nowMillis = 10_900, processStartMillis = 10_000))
    }

    @Test
    fun theWindowOfAColdStartEndsAfterFiveSeconds() {
        assertTrue(ProcessStarts().coldStart(nowMillis = 15_000, processStartMillis = 10_000))
        assertFalse(ProcessStarts().coldStart(nowMillis = 15_001, processStartMillis = 10_000))
    }
}
