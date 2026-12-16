package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.timers.CookingTimer
import io.github.tycho991.kombu.timers.TimerSystem
import java.util.concurrent.ConcurrentHashMap

/** A timer system that records what Kombu asked of Android, for tests without alarms and notifications. */
class FakeTimerSystem : TimerSystem {
    override var exactAlarms: Boolean = true
    override var canNotify: Boolean = true

    /** The alarms set, by timer; set from the timers' coroutines and read by the tests' thread. */
    val scheduled: MutableMap<String, Long> = ConcurrentHashMap()
    val shown: MutableMap<String, String> = ConcurrentHashMap()

    override fun schedule(timer: CookingTimer) {
        scheduled[timer.id] = checkNotNull(timer.endsAt)
    }

    override fun unschedule(timer: CookingTimer) {
        scheduled -= timer.id
    }

    override fun showRunning(timer: CookingTimer) {
        shown[timer.id] = if (timer.paused) "paused" else "running"
    }

    override fun showAlarm(timer: CookingTimer) {
        shown[timer.id] = "alarm"
    }

    override fun hide(timer: CookingTimer) {
        shown -= timer.id
    }
}
