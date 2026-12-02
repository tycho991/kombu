package io.github.tycho991.kombu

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
 * Tells a cold start from the other starts (design D8 of app-icon). When Android starts the process to show an
 * activity, it queues that activity's creation right after the application's; a message the application posts to
 * the main thread therefore runs only after the activity was created. When a worker, an alarm or a broadcast started
 * the process, the message runs first, and a later activity is no cold start.
 */
internal class ProcessStarts {
    private val created = AtomicBoolean(false)

    @Volatile
    private var firstPostRan = false

    /** Called by the message the application posts to the main thread when it is created. */
    fun onFirstPost() {
        firstPostRan = true
    }

    /** `true` for the first activity of a process, if it was created before the application's first post ran. */
    fun coldStart(): Boolean = created.compareAndSet(false, true) && !firstPostRan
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
