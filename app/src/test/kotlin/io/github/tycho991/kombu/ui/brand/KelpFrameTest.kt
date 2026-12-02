package io.github.tycho991.kombu.ui.brand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The motion of the motif (spec app-icon, "Motif in motion"; design D3). */
class KelpFrameTest {
    /** How far the pose moves the point ([x], [y]) about the pivot. */
    private fun FrondPose.shift(x: Float, y: Float, pivotX: Float, pivotY: Float): Float {
        val m = affine(pivotX, pivotY)
        return hypot(m[0] * x + m[2] * y + m[4] - x, m[1] * x + m[3] * y + m[5] - y)
    }

    @Test
    fun theFrondsAreUprightWhenTheMotifStarts() {
        val start = kelpFrame(0)

        listOf(start.large, start.small).forEach { pose ->
            assertEquals(0f, pose.skewDegrees, EPSILON)
            assertEquals(0f, pose.rotationDegrees, EPSILON)
        }
    }

    @Test
    fun theStillMotifHasUprightFrondsAndNoBubbles() {
        val still = stillFrame()

        assertEquals(0f, still.large.skewDegrees, EPSILON)
        assertEquals(0f, still.small.skewDegrees, EPSILON)
        assertTrue(still.bubbles.isEmpty())
    }

    @Test
    fun theMotionRepeats() {
        val period = SWAY_PERIOD_MILLIS * BACK_WAVE_PERIOD_MILLIS * FRONT_WAVE_PERIOD_MILLIS
        val later = SWAY_RAMP_MILLIS + 1_234
        val first = kelpFrame(later)
        val again = kelpFrame(later + period * 10)

        assertEquals(first.large.skewDegrees, again.large.skewDegrees, EPSILON)
        assertEquals(first.backWave.dx, again.backWave.dx, EPSILON)
        assertEquals(first.frontWave.dx, again.frontWave.dx, EPSILON)
    }

    @Test
    fun theTipSwaysMoreThanTheBase() {
        // A quarter period after the first whole one, when the sway is at its widest.
        val swaying = kelpFrame(SWAY_PERIOD_MILLIS * 5 / 4).large
        val pivotX = KelpGeometry.LARGE_BASE_X
        val pivotY = KelpGeometry.LARGE_BASE_Y

        val tip = swaying.shift(KelpGeometry.LARGE_TIP_X, KelpGeometry.LARGE_TIP_Y, pivotX, pivotY)
        val base = swaying.shift(pivotX, pivotY, pivotX, pivotY)

        assertTrue(tip > 5f)
        assertEquals(0f, base, EPSILON)
    }

    @Test
    fun theSmallFrondFollowsTheLargeOne() {
        val time = SWAY_RAMP_MILLIS + SWAY_PERIOD_MILLIS
        val large = kelpFrame(time).large.skewDegrees
        val small = kelpFrame(time + SMALL_FROND_LAG_MILLIS).small.skewDegrees

        assertEquals(large / 7f, small / 8f, EPSILON)
    }

    @Test
    fun theWavesMoveInOppositeDirections() {
        val now = kelpFrame(1_000)
        val later = kelpFrame(1_500)

        assertTrue(later.backWave.dx < now.backWave.dx)
        assertTrue(later.frontWave.dx > now.frontWave.dx)
    }

    @Test
    fun theWavesNeverShowTheirEnds() {
        (0L..20_000L step 100).map(::kelpFrame).forEach { frame ->
            assertTrue(frame.backWave.dx in -KelpGeometry.WAVE_PERIOD..0f)
            assertTrue(frame.frontWave.dx in -KelpGeometry.WAVE_PERIOD..0f)
        }
    }

    @Test
    fun everyBubbleLeavesTheMotifAndFadesBeforeItStartsAgain() {
        val frames = (0L..20_000L step 20).map(::kelpFrame)
        frames.first().bubbles.indices.forEach { index ->
            val track = frames.map { it.bubbles[index] }
            val restarts = track.zipWithNext().filter { (before, after) -> after.y > before.y }
            assertTrue("bubble $index never restarted", restarts.isNotEmpty())
            restarts.forEach { (before, _) ->
                assertTrue(before.y < KelpGeometry.VISIBLE_START)
                assertTrue(before.alpha < 0.05f)
            }
        }
    }

    @Test
    fun bubblesLeaveTheMotifWithinTenSeconds() {
        val left = (0L..10_000L step 20).map(::kelpFrame)
            .flatMap { frame -> frame.bubbles.withIndex().filter { it.value.visibleAboveTheMotif() } }
            .map { it.index }
            .toSet()

        assertTrue("only ${left.size} bubbles left the motif", left.size >= 3)
    }

    @Test
    fun theCalmTempoIsSlower() {
        val time = SWAY_RAMP_MILLIS * 2
        val brisk = abs(kelpFrame(time + 500).backWave.dx - kelpFrame(time).backWave.dx)
        val calm = abs(kelpFrame(time + 500, calm = true).backWave.dx - kelpFrame(time, calm = true).backWave.dx)

        assertEquals(brisk / 1.5f, calm, 0.01f)
    }

    private fun BubbleState.visibleAboveTheMotif() = y < KelpGeometry.VISIBLE_START && alpha > 0.3f

    private companion object {
        const val EPSILON = 0.001f
    }
}
