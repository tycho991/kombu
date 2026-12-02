package io.github.tycho991.kombu.ui.brand

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * The sway of a frond: a skew about its base, so that the tip moves more than the base, and a small turn
 * (design D3 of app-icon). Both are 0 for an upright frond.
 */
internal data class FrondPose(val skewDegrees: Float, val rotationDegrees: Float) {
    /**
     * The 2D affine map of the pose about the pivot ([pivotX], [pivotY]) as `[a, b, c, d, e, f]`, so that a point
     * (x, y) moves to (a·x + c·y + e, b·x + d·y + f): first the skew, then a turn that leans the frond the same way.
     */
    fun affine(pivotX: Float, pivotY: Float): FloatArray {
        val k = tan(skewDegrees.toRadians())
        val cos = cos(rotationDegrees.toRadians())
        val sin = sin(rotationDegrees.toRadians())
        // R · S with S = [[1, k], [0, 1]] and R the turn by -rotation, which leans the top the way the skew does.
        val a = cos
        val b = -sin
        val c = cos * k + sin
        val d = cos - sin * k
        val e = pivotX - (a * pivotX + c * pivotY)
        val f = pivotY - (b * pivotX + d * pivotY)
        return floatArrayOf(a, b, c, d, e, f)
    }
}

/** The offset of a wave on the grid. */
internal data class WaveOffset(val dx: Float, val dy: Float)

/** A bubble on the grid: its centre, radius and opacity. */
internal data class BubbleState(val x: Float, val y: Float, val radius: Float, val alpha: Float)

/** Everything that moves in the motif at one moment (design D3 of app-icon). */
internal data class KelpFrame(
    val large: FrondPose,
    val small: FrondPose,
    val backWave: WaveOffset,
    val frontWave: WaveOffset,
    val bubbles: List<BubbleState>,
)

/** One bubble's path: where it starts, how big it is, how long it takes to rise and where in its rise it begins. */
private class BubbleRise(
    val x: Float,
    val startY: Float,
    val radius: Float,
    val periodMillis: Long,
    val offsetMillis: Long,
    val wobbleMillis: Long,
)

/** The time over which the sway grows from upright to its full size, so that the motif starts calmly. */
internal const val SWAY_RAMP_MILLIS = 2_000L

/** There and back of a frond. */
internal const val SWAY_PERIOD_MILLIS = 10_400L

/** How far the small frond lags behind the large one. */
internal const val SMALL_FROND_LAG_MILLIS = 1_300L

/** One wave period of the back wave, to the left. */
internal const val BACK_WAVE_PERIOD_MILLIS = 10_000L

/** One wave period of the front wave, to the right. */
internal const val FRONT_WAVE_PERIOD_MILLIS = 7_000L

/** How high a bubble rises: to above the top of the motif, into the space the composable leaves for it. */
internal const val BUBBLE_END_Y = -12f

/** How much slower everything moves in the calm tempo. */
private const val CALM_FACTOR = 1.5

private const val LARGE_SKEW = 7f
private const val LARGE_TURN = 2.5f
private const val SMALL_SKEW = 8f
private const val SMALL_TURN = 3f
private const val WAVE_RISE = 1.3f
private const val BACK_RISE_MILLIS = 8_000L
private const val FRONT_RISE_MILLIS = 6_400L
private const val FRONT_RISE_PHASE = 1.0
private const val WOBBLE = 1.6f
private const val BUBBLE_ALPHA = 0.95f
private const val FADE_IN = 0.08f
private const val FADE_OUT = 0.8f
private const val RISE_EASING = 1.3

private val BUBBLES = listOf(
    BubbleRise(x = 36f, startY = 84f, radius = 2.4f, periodMillis = 6_000, offsetMillis = 0, wobbleMillis = 3_200),
    BubbleRise(x = 49f, startY = 86f, radius = 1.6f, periodMillis = 7_500, offsetMillis = 2_500, wobbleMillis = 4_200),
    BubbleRise(x = 61f, startY = 85f, radius = 2.8f, periodMillis = 5_200, offsetMillis = 4_000, wobbleMillis = 3_200),
    BubbleRise(x = 71f, startY = 86f, radius = 1.8f, periodMillis = 8_000, offsetMillis = 6_000, wobbleMillis = 4_200),
    BubbleRise(x = 43f, startY = 87f, radius = 1.3f, periodMillis = 6_600, offsetMillis = 1_200, wobbleMillis = 3_200),
)

/**
 * The motif at [timeMillis] after it started to move (design D3 of app-icon): the fronds sway, slowly growing into
 * their sway over [SWAY_RAMP_MILLIS], the waves move in opposite directions and rise and fall, and five bubbles rise
 * from the waves to above the motif. All motions repeat; [calm] makes every one 1.5 times as long.
 */
internal fun kelpFrame(timeMillis: Long, calm: Boolean = false): KelpFrame {
    val scale = if (calm) CALM_FACTOR else 1.0
    val t = timeMillis / scale
    val ramp = smoothStep((timeMillis.toDouble() / (SWAY_RAMP_MILLIS * scale)).coerceAtMost(1.0))
    val large = sway(t, ramp)
    val small = sway(t - SMALL_FROND_LAG_MILLIS, ramp)
    return KelpFrame(
        large = FrondPose((large * LARGE_SKEW).toFloat(), (large * LARGE_TURN).toFloat()),
        small = FrondPose((small * SMALL_SKEW).toFloat(), (small * SMALL_TURN).toFloat()),
        backWave = WaveOffset(
            dx = -KelpGeometry.WAVE_PERIOD * fraction(t, BACK_WAVE_PERIOD_MILLIS),
            dy = (WAVE_RISE * sin(2 * PI * t / BACK_RISE_MILLIS)).toFloat(),
        ),
        frontWave = WaveOffset(
            dx = KelpGeometry.WAVE_PERIOD * (fraction(t, FRONT_WAVE_PERIOD_MILLIS) - 1f),
            dy = (WAVE_RISE * sin(2 * PI * t / FRONT_RISE_MILLIS + FRONT_RISE_PHASE)).toFloat(),
        ),
        bubbles = BUBBLES.map { bubble(it, t) },
    )
}

/** The motif standing still, with the fronds upright and no bubbles (design D5 of app-icon). */
internal fun stillFrame(): KelpFrame = kelpFrame(0).copy(bubbles = emptyList())

/** The sway between -1 and 1 at [t], an ease in and out like a current, scaled by the start-up [ramp]. */
private fun sway(t: Double, ramp: Double): Double = ramp * sin(2 * PI * t / SWAY_PERIOD_MILLIS)

private fun bubble(rise: BubbleRise, t: Double): BubbleState {
    val progress = fraction(t + rise.offsetMillis, rise.periodMillis)
    val height = rise.startY - BUBBLE_END_Y
    val alpha = when {
        progress < FADE_IN -> BUBBLE_ALPHA * progress / FADE_IN
        progress > FADE_OUT -> BUBBLE_ALPHA * (1f - progress) / (1f - FADE_OUT)
        else -> BUBBLE_ALPHA
    }
    return BubbleState(
        x = rise.x + (WOBBLE * sin(2 * PI * t / rise.wobbleMillis)).toFloat(),
        y = rise.startY - height * progress.toDouble().pow(RISE_EASING).toFloat(),
        radius = rise.radius,
        alpha = alpha,
    )
}

/** Where [t] lies in its current period of [periodMillis], from 0 to below 1. */
private fun fraction(t: Double, periodMillis: Long): Float {
    val within = t.mod(periodMillis.toDouble())
    return (within / periodMillis).toFloat()
}

/** An ease from 0 to 1 that starts and ends gently. */
private fun smoothStep(x: Double): Double = (1 - cos(PI * x)) / 2

private fun Float.toRadians(): Float = Math.toRadians(toDouble()).toFloat()
