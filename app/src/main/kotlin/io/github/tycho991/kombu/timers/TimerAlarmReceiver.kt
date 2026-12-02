package io.github.tycho991.kombu.timers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tycho991.kombu.KombuApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Receives the alarm at the end of a cooking timer and the actions of timer notifications (design D5 of
 * cooking-mode). The system delivers the alarm also when Kombu's process was killed; the receiver then starts it.
 */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val application = context.applicationContext as? KombuApplication ?: return
        // A process this alarm started is not started to show an activity (design D8 of app-icon).
        application.starts.ranInBackground()
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val timers = application.container.timers
        val pending = goAsync()
        scope.launch {
            try {
                handle(timers, intent, id)
            } finally {
                pending.finish()
            }
        }
    }

    /** The receiver's actions; tests call this directly. */
    internal companion object {
        const val ACTION_RING = "io.github.tycho991.kombu.timer.RING"
        const val ACTION_DISMISS = "io.github.tycho991.kombu.timer.DISMISS"
        const val ACTION_EXTEND = "io.github.tycho991.kombu.timer.EXTEND"
        const val ACTION_PAUSE = "io.github.tycho991.kombu.timer.PAUSE"
        const val ACTION_RESUME = "io.github.tycho991.kombu.timer.RESUME"
        const val ACTION_CANCEL = "io.github.tycho991.kombu.timer.CANCEL"
        const val EXTRA_ID = "io.github.tycho991.kombu.extra.TIMER_ID"
        const val EXTRA_MILLIS = "io.github.tycho991.kombu.extra.MILLIS"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        suspend fun handle(timers: CookingTimers, intent: Intent, id: String) {
            when (intent.action) {
                ACTION_RING -> timers.ring(id)
                ACTION_EXTEND -> timers.extend(id, intent.getLongExtra(EXTRA_MILLIS, 0).milliseconds)
                ACTION_PAUSE -> timers.pause(id)
                ACTION_RESUME -> timers.resume(id)
                ACTION_DISMISS, ACTION_CANCEL -> timers.cancel(id)
            }
        }
    }
}
