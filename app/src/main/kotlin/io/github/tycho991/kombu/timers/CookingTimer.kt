package io.github.tycho991.kombu.timers

import kotlinx.serialization.Serializable
import kotlin.math.abs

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
) {
    /** Whether the timer started in [boot]; see [Boot]. */
    fun startedIn(boot: Boot): Boolean = when {
        bootCount != null && boot.count != null -> bootCount == boot.count
        bootedAt != null -> abs(bootedAt - boot.bootedAt) <= Boot.SLACK_MILLIS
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
 * A boot of the device, to drop timers whose alarms a reboot removed (design D5 of cooking-mode): its [count] from the
 * system where readable, and the wall-clock time [bootedAt] it started, which stands in for the count where the system
 * does not tell it. That time moves with a change of the clock, so it only counts as the same boot within
 * [SLACK_MILLIS].
 */
data class Boot(val count: Int?, val bootedAt: Long) {
    companion object {
        /** How far the start of the same boot may seem to move, as the clock is set by the network. */
        const val SLACK_MILLIS = 60_000L
    }
}
