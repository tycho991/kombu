package io.github.tycho991.kombu

import android.app.ActivityManager
import android.os.Build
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
 * are wall-clock milliseconds, as core-splashscreen reports the animation's start; a start of 0 means unknown.
 */
internal fun startScreenWait(
    coldStart: Boolean,
    animated: Boolean,
    animationStartMillis: Long,
    animationDurationMillis: Long,
    nowMillis: Long,
): Long = if (coldStart && animated && animationStartMillis > 0) {
    (animationStartMillis + animationDurationMillis - nowMillis).coerceIn(0L, START_ANIMATION_MILLIS)
} else {
    0L
}

/**
 * Tells a cold start from the other starts (design D8 of app-icon): the first activity of a process that Android
 * started to show it, [startedForLaunch]. A process that a worker or an alarm started earlier is already running when
 * the user opens Kombu, so its first activity is no cold start.
 */
internal class ProcessStarts(private val startedForLaunch: Boolean) {
    private val created = AtomicBoolean(false)

    /** `true` for the first activity of a process started to show it, and only once. */
    fun coldStart(): Boolean = created.compareAndSet(false, true) && startedForLaunch

    /** Reading the process's start. */
    companion object {
        /**
         * Whether Android started this process to show an activity: while the application is created, such a
         * process is in the foreground, one started for a worker, an alarm or a broadcast is not.
         */
        fun startedForLaunch(): Boolean {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }
    }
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
