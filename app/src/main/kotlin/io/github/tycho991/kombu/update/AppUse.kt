package io.github.tycho991.kombu.update

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Counts Kombu's started activities, so that the updater installs only when none is shown (spec "Not while in
 * use", design D5). The application registers it at start; [listener] learns when the user leaves the app and
 * when they come back.
 */
class AppUse : Application.ActivityLifecycleCallbacks {
    private val started = AtomicInteger()

    /** Told when the last activity stops and when the first one starts again. */
    @Volatile
    var listener: Listener? = null

    @Volatile
    private var leftAt = Long.MIN_VALUE / 2

    /** Whether one of Kombu's screens is shown. */
    val screenShown: Boolean get() = started.get() > 0

    /** Whether the user left Kombu less than [minutes] ago; a short switch to another app should not install. */
    fun leftWithin(minutes: Long): Boolean =
        !screenShown && SystemClock.elapsedRealtime() - leftAt < TimeUnit.MINUTES.toMillis(minutes)

    /** What happens when the user leaves Kombu or comes back. */
    interface Listener {
        /** No screen of Kombu is shown any more. */
        fun onLeft()

        /** A screen of Kombu is shown again. */
        fun onReturned()
    }

    override fun onActivityStarted(activity: Activity) {
        if (started.incrementAndGet() == 1) listener?.onReturned()
    }

    override fun onActivityStopped(activity: Activity) {
        if (started.decrementAndGet() == 0) {
            // The time since boot, which a change of the clock does not move.
            leftAt = SystemClock.elapsedRealtime()
            listener?.onLeft()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
