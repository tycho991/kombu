package io.github.tycho991.kombu

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.annotation.VisibleForTesting
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.core.view.children
import androidx.lifecycle.lifecycleScope
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import io.github.tycho991.kombu.ui.brand.animatorDurationScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/** How long the animated icon plays at the normal animation speed (design D2). */
internal const val START_ANIMATION_MILLIS = 1_500L

/** How long the start screen fades out after it has waited for its animation. */
internal const val FADE_OUT_MILLIS = 200L

/**
 * How long the start screen stays after Kombu is ready (spec app-icon, "The animation on a cold start"): on a cold
 * start with an animation, the rest of the animation; otherwise nothing. The times are wall-clock milliseconds, as
 * core-splashscreen reports the animation's start; a start of 0 means unknown. A duration of 0, which Android 13 and
 * later may report, means the length the animated icon is built for. Android plays the icon at the animator duration
 * scale of its settings, so the duration is multiplied by [durationScale], and the wait is never longer than
 * [START_ANIMATION_MILLIS] at that scale.
 */
internal fun startScreenWait(
    coldStart: Boolean,
    animated: Boolean,
    animationStartMillis: Long,
    animationDurationMillis: Long,
    nowMillis: Long,
    durationScale: Float = 1f,
): Long {
    if (!coldStart || !animated || animationStartMillis <= 0) return 0L
    // At a scale of 0 ("Remove animations") the limit is 0, so nothing waits.
    val scale = durationScale.coerceAtLeast(0f)
    val duration = if (animationDurationMillis > 0) animationDurationMillis else START_ANIMATION_MILLIS
    val longest = (START_ANIMATION_MILLIS * scale).toLong()
    return (animationStartMillis + (duration * scale).toLong() - nowMillis).coerceIn(0L, longest)
}

/**
 * How soon after its process started the first activity must be created to count as a cold start (design D8 of
 * app-icon). A launch from scratch creates it within this time even on a slow device.
 */
internal const val COLD_START_WINDOW_MILLIS = 5_000L

/**
 * Tells a cold start from the other starts (design D8 of app-icon): the first activity of a process, created within
 * [COLD_START_WINDOW_MILLIS] after the process started, with no receiver or worker run before it. The times are on
 * the elapsed-realtime clock, which also counts deep sleep.
 */
internal class ProcessStarts {
    /** Who reached Kombu first in this process: nobody yet, a receiver or worker, or an activity. */
    private val first = AtomicInteger(NOBODY)

    /**
     * Called by the receivers first thing and by WorkManager's worker factory when it creates a worker: if no activity
     * reached Kombu yet, the process did not start to show one. After the first activity it changes nothing.
     */
    fun ranInBackground() {
        first.compareAndSet(NOBODY, BACKGROUND)
    }

    /** Whether an activity reached Kombu before any receiver or worker. */
    @get:VisibleForTesting
    val activityFirst: Boolean get() = first.get() == ACTIVITY

    /**
     * `true` once at most: for the first activity of a process that started at [processStartMillis], seen at
     * [nowMillis], if no receiver or worker reached Kombu before it.
     */
    fun coldStart(
        nowMillis: Long = SystemClock.elapsedRealtime(),
        processStartMillis: Long = Process.getStartElapsedRealtime(),
    ): Boolean = first.compareAndSet(NOBODY, ACTIVITY) && nowMillis - processStartMillis in 0..COLD_START_WINDOW_MILLIS

    private companion object {
        const val NOBODY = 0
        const val BACKGROUND = 1
        const val ACTIVITY = 2
    }
}

/**
 * Marks the process as started in the background whenever WorkManager creates a worker, before the worker runs
 * (design D8 of app-icon), and leaves the creation itself to WorkManager's default.
 */
internal class BackgroundStartWorkerFactory(private val starts: ProcessStarts) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        starts.ranInBackground()
        return null
    }
}

/**
 * Removes the start screen of [provider]: on a cold start after the rest of its icon's animation, with a short fade,
 * otherwise at once (design D8 of app-icon).
 */
internal fun ComponentActivity.exitStartScreen(provider: SplashScreenViewProvider, coldStart: Boolean) {
    val wait = startScreenWait(
        coldStart = coldStart,
        animated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        animationStartMillis = provider.iconAnimationStartMillis,
        animationDurationMillis = provider.iconAnimationDurationMillis,
        nowMillis = System.currentTimeMillis(),
        durationScale = animatorDurationScale(this),
    )
    if (wait == 0L) {
        provider.remove()
        return
    }
    lifecycleScope.launch {
        delay(wait)
        fadeOut(provider.view, provider::remove)
    }
}

/**
 * Fades [view] out over [FADE_OUT_MILLIS], then calls [end]. On Android 12 and later the start screen draws its
 * animated icon in a [SurfaceView], whose surface takes only its own view's alpha, not that of its parents; every
 * [SurfaceView] inside [view] therefore fades along, or the motif would stay opaque until [end] removes it.
 */
@VisibleForTesting
internal fun fadeOut(view: View, end: () -> Unit) {
    view.surfaceViews().forEach { it.animate().alpha(0f).setDuration(FADE_OUT_MILLIS).start() }
    view.animate().alpha(0f).setDuration(FADE_OUT_MILLIS).withEndAction(end).start()
}

/** The [SurfaceView]s in this view's tree, this view included. */
private fun View.surfaceViews(): Sequence<SurfaceView> = sequence {
    if (this@surfaceViews is SurfaceView) yield(this@surfaceViews)
    if (this@surfaceViews is ViewGroup) children.forEach { yieldAll(it.surfaceViews()) }
}
