package io.github.tycho991.kombu

import android.os.Build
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
 * start with an animation, the rest of the animation, at most [START_ANIMATION_MILLIS]; otherwise nothing.
 */
internal fun startScreenWait(coldStart: Boolean, animated: Boolean, animationEndMillis: Long, nowMillis: Long): Long =
    if (coldStart && animated) (animationEndMillis - nowMillis).coerceIn(0L, START_ANIMATION_MILLIS) else 0L

/** Tells the first activity of a process, a cold start, from the later ones (design D8 of app-icon). */
internal class ProcessStarts {
    private val created = AtomicBoolean(false)

    /** `true` for the first call in the process only. */
    fun firstActivity(): Boolean = created.compareAndSet(false, true)
}

/**
 * Removes the start screen of [provider]: on a cold start after the rest of its icon's animation, with a short fade,
 * otherwise at once (design D8 of app-icon).
 */
internal fun ComponentActivity.exitStartScreen(provider: SplashScreenViewProvider, coldStart: Boolean) {
    val animated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !animationsOff(this)
    val end = provider.iconAnimationStartMillis + provider.iconAnimationDurationMillis
    val wait = startScreenWait(coldStart, animated, end, SystemClock.uptimeMillis())
    if (wait == 0L) {
        provider.remove()
        return
    }
    lifecycleScope.launch {
        delay(wait)
        provider.view.animate().alpha(0f).setDuration(FADE_OUT_MILLIS).withEndAction(provider::remove).start()
    }
}
