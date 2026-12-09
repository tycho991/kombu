package io.github.tycho991.kombu.timers

import kotlinx.serialization.Serializable

/**
 * A cooking timer started from a step (spec cooking-mode, "Running timers", design D5). It runs while [endsAt] is
 * set, is paused with [remainingMillis] left otherwise, and [ringing] once its alarm went off.
 *
 * @property id a random identifier.
 * @property localId the recipe the timer belongs to.
 * @property recipeName the recipe's name when the timer started, for notifications after the recipe is gone.
 * @property step the step (from 1) the timer was started from.
 * @property label the duration as written in the step, for example `10–15 Min.`.
 * @property extensionMillis the rest of a range (`max − min`) the user can add when the timer ends, or `null`.
 * @property endsAt the wall-clock time in milliseconds when a running timer ends, `null` while paused.
 * @property remainingMillis what is left while paused, `null` while running.
 * @property ringing whether the alarm went off and the user has not dismissed it yet.
 * @property bootCount the device's boot count when the timer started, `null` where the system does not tell it;
 *   alarms do not survive a reboot.
 * @property bootedAt the wall-clock time in milliseconds of the boot the timer started in, `null` for timers stored
 *   before Kombu kept it.
 * @property uptimeAtStart how long the device had been running when the timer started, in milliseconds, `null` for
 *   timers stored before Kombu kept it.
 */
@Serializable
data class CookingTimer(
    val id: String,
    val localId: Long,
    val recipeName: String,
    val step: Int,
    val label: String,
    val extensionMillis: Long? = null,
    val endsAt: Long? = null,
    val remainingMillis: Long? = null,
    val ringing: Boolean = false,
    val bootCount: Int? = null,
    val bootedAt: Long? = null,
    val uptimeAtStart: Long? = null,
) {
    /**
     * Whether the timer started in [boot]. Where the system tells no boot count, a reboot shows in two ways: the device
     * has run for less time than when the timer started, or its boot started later than the old boot plus the time
     * the old boot had run when the timer started. A change of the clock moves the start of the boot as well, but only
     * by itself, so it counts as the same boot unless it moves the clock forward by more than [uptimeAtStart], and at
     * least [Boot.SLACK_MILLIS] for a timer started right after the boot, when the network may still set the clock.
     */
    fun startedIn(boot: Boot): Boolean = when {
        bootCount != null && boot.count != null -> bootCount == boot.count

        bootedAt != null && uptimeAtStart != null ->
            boot.uptime >= uptimeAtStart && boot.bootedAt - bootedAt < maxOf(uptimeAtStart, Boot.SLACK_MILLIS)

        else -> false
    }

    /** Whether the timer waits paused. */
    val paused: Boolean get() = endsAt == null && !ringing

    /** The stable number of this timer's notification. */
    val notificationId: Int get() = id.hashCode()

    /** The time left at [now], never negative. */
    fun remaining(now: Long): Long = when {
        ringing -> 0
        endsAt != null -> (endsAt - now).coerceAtLeast(0)
        else -> remainingMillis ?: 0
    }

    /** Whether the timer is over at [now], also before its alarm was delivered. */
    fun ended(now: Long): Boolean = ringing || (endsAt != null && endsAt <= now)
}

/**
 * A boot of the device, to drop timers whose alarms a reboot removed (design D5 of cooking-mode).
 *
 * @property count the system's boot count where readable.
 * @property bootedAt the wall-clock time in milliseconds the boot started; it moves with a change of the clock.
 * @property uptime how long the device has been running in this boot, in milliseconds; a change of the clock leaves
 *   it alone.
 */
data class Boot(val count: Int?, val bootedAt: Long, val uptime: Long) {
    companion object {
        /** How far the network may set the clock forward soon after a boot. */
        const val SLACK_MILLIS = 60_000L
    }
}
