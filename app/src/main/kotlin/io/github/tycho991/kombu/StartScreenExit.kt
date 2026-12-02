package io.github.tycho991.kombu

import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.lifecycleScope
import io.github.tycho991.kombu.ui.brand.animationsOff
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** The longest the start screen waits for its animation; the animated icon plays for this long (design D2). */
internal const val START_ANIMATION_MILLIS = 1_000L

/** How long the start screen fades out after it has waited for its animation. */
private const val FADE_OUT_MILLIS = 200L

/**
 * How long the start screen stays after Kombu is ready (spec app-icon, "The animation on a cold start"): on a cold
 * start with an animation, the rest of the animation, at most [START_ANIMATION_MILLIS]; otherwise nothing. The times
 * are wall-clock milliseconds, as core-splashscreen reports the animation's start; a start of 0 means unknown. A
 * duration of 0, which Android 13 and later may report, means the length the animated icon is built for.
 */
internal fun startScreenWait(
    coldStart: Boolean,
    animated: Boolean,
    animationStartMillis: Long,
    animationDurationMillis: Long,
    nowMillis: Long,
): Long {
    if (!coldStart || !animated || animationStartMillis <= 0) return 0L
    val duration = if (animationDurationMillis > 0) animationDurationMillis else START_ANIMATION_MILLIS
    return (animationStartMillis + duration - nowMillis).coerceIn(0L, START_ANIMATION_MILLIS)
}

/**
 * How soon after its process started the first activity must be created to count as a cold start (design D8 of
 * app-icon). A launch from scratch creates it within this time even on a slow device; a process that a worker or an
 * alarm started earlier has usually been running for minutes when the user opens Kombu.
 */
internal const val COLD_START_WINDOW_MILLIS = 5_000L

/**
 * Tells a cold start from the other starts (design D8 of app-icon): the first activity of a process, created within
 * [COLD_START_WINDOW_MILLIS] after the process started. The times are on the uptime clock.
 */
internal class ProcessStarts {
    private val created = AtomicBoolean(false)

    /** `true` once: for the first activity of a process that started at [processStartMillis], seen at [nowMillis]. */
    fun coldStart(
        nowMillis: Long = SystemClock.uptimeMillis(),
        processStartMillis: Long = Process.getStartUptimeMillis(),
    ): Boolean = created.compareAndSet(false, true) && nowMillis - processStartMillis in 0..COLD_START_WINDOW_MILLIS
}

/**
 * Removes the start screen of [provider]: on a cold start after the rest of its icon's animation, with a short fade,
 * otherwise at once (design D8 of app-icon).
 */
internal fun ComponentActivity.exitStartScreen(provider: SplashScreenViewProvider, coldStart: Boolean) {
    val animated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !animationsOff(this)
    val wait = startScreenWait(
        coldStart = coldStart,
        animated = animated,
        animationStartMillis = provider.iconAnimationStartMillis,
        animationDurationMillis = provider.iconAnimationDurationMillis,
        nowMillis = System.currentTimeMillis(),
    )
    if (wait == 0L) {
        provider.remove()
        return
    }
    lifecycleScope.launch {
        delay(wait)
        provider.view.animate().alpha(0f).setDuration(FADE_OUT_MILLIS).withEndAction(provider::remove).start()
    }
}
