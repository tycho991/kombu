package io.github.tycho991.kombu.timers

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.time.Duration

/** File name of the timer store; a timer from before a reboot is dropped, so it needs no backup. */
const val TIMERS_DATASTORE_NAME = "timers"

/** What [CookingTimers] needs from Android: alarms and notifications (design D5 of cooking-mode). */
interface TimerSystem {
    /** Whether exact alarms are allowed; without them an alarm may ring late. */
    val exactAlarms: Boolean

    /** Whether Kombu may show notifications, so that a timer can ring outside the app. */
    val canNotify: Boolean

    /** Schedules the alarm at the end of the running [timer]. */
    fun schedule(timer: CookingTimer)

    /** Cancels the alarm of [timer]. */
    fun unschedule(timer: CookingTimer)

    /** Shows the ongoing notification of a running or paused [timer]. */
    fun showRunning(timer: CookingTimer)

    /** Shows the ringing notification of an ended [timer]. */
    fun showAlarm(timer: CookingTimer)

    /** Removes the notification of [timer]. */
    fun hide(timer: CookingTimer)
}

/**
 * The running cooking timers (spec cooking-mode, "Running timers", "Timers outside the app", design D5). They are
 * stored, so they survive leaving the app and the process being killed; the alarm of each running timer is
 * scheduled with the system, which delivers it to [TimerAlarmReceiver] even without a running process. This is the
 * only place that schedules timer alarms and posts timer notifications.
 *
 * @param boot the device's current boot; timers from another boot are dropped, their alarms are gone.
 */
class CookingTimers(
    private val store: DataStore<Preferences>,
    private val system: TimerSystem,
    private val boot: () -> Boot,
    /** The wall-clock time in milliseconds, also for showing remaining times. */
    val clock: () -> Long = System::currentTimeMillis,
) {
    /** The timers of this boot in the order they were started. */
    val timers: Flow<List<CookingTimer>> = store.data.map {
        val current = boot()
        read(it).filter { timer -> timer.startedIn(current) }
    }

    /** Whether alarms ring on time; see [TimerSystem.exactAlarms]. */
    val exactAlarms: Boolean get() = system.exactAlarms

    /** Whether timers can ring outside the app; see [TimerSystem.canNotify]. */
    val canNotify: Boolean get() = system.canNotify

    /**
     * Starts a timer of [duration] for [step] of the recipe [localId]; [extension] is the rest of a range, which the
     * user can add when it ends.
     */
    suspend fun start(
        localId: Long,
        recipeName: String,
        step: Int,
        label: String,
        duration: Duration,
        extension: Duration? = null,
    ): CookingTimer {
        val timer = CookingTimer(
            id = UUID.randomUUID().toString(),
            localId = localId,
            recipeName = recipeName,
            step = step,
            label = label,
            extensionMillis = extension?.inWholeMilliseconds,
            endsAt = clock() + duration.inWholeMilliseconds,
        ).let { started ->
            val current = boot()
            started.copy(bootCount = current.count, bootedAt = current.bootedAt, uptimeAtStart = current.uptime)
        }
        update { it + timer }
        running(timer)
        return timer
    }

    /** Pauses the running timer [id] with the time it has left. */
    suspend fun pause(id: String) {
        val now = clock()
        val timer = change(id, { it.endsAt != null && !it.ringing }) {
            it.copy(endsAt = null, remainingMillis = it.remaining(now))
        } ?: return
        system.unschedule(timer)
        system.showRunning(timer)
    }

    /** Lets the paused timer [id] run on with the time it had left. */
    suspend fun resume(id: String) {
        val now = clock()
        val timer = change(id, { it.paused }) {
            it.copy(endsAt = now + (it.remainingMillis ?: 0), remainingMillis = null)
        } ?: return
        running(timer)
    }

    /** Adds [by] to the timer [id]; an ended timer runs again for that long, a paused one stays paused. */
    suspend fun extend(id: String, by: Duration) {
        val now = clock()
        val timer = change(id, { true }) {
            when {
                it.paused -> it.copy(remainingMillis = it.remaining(now) + by.inWholeMilliseconds)

                else -> {
                    val from = if (it.ended(now)) now else it.endsAt ?: now
                    it.copy(endsAt = from + by.inWholeMilliseconds, ringing = false, extensionMillis = null)
                }
            }
        } ?: return
        if (timer.paused) system.showRunning(timer) else running(timer)
    }

    /** The alarm of the timer [id] went off: it rings until the user dismisses it. */
    suspend fun ring(id: String) {
        val timer = change(id, { !it.paused }) { it.copy(ringing = true) } ?: return
        system.showAlarm(timer)
    }

    /** Stops and removes the timer [id], running, paused or ringing; for a ringing timer this dismisses it. */
    suspend fun cancel(id: String) {
        val removed = store.data.first().let(::read).firstOrNull { it.id == id } ?: return
        update { timers -> timers.filterNot { it.id == id } }
        system.unschedule(removed)
        system.hide(removed)
    }

    /** Removes timers from before the last reboot; their alarms no longer exist (design D5). */
    suspend fun dropStale() {
        val current = boot()
        update { timers -> timers.filter { it.startedIn(current) } }
    }

    private fun running(timer: CookingTimer) {
        system.schedule(timer)
        system.showRunning(timer)
    }

    /** Replaces the timer [id] by [transform] if it [applies]; returns the new timer, or `null` if nothing changed. */
    private suspend fun change(
        id: String,
        applies: (CookingTimer) -> Boolean,
        transform: (CookingTimer) -> CookingTimer,
    ): CookingTimer? {
        var changed: CookingTimer? = null
        update { timers ->
            changed = null
            timers.map { timer ->
                if (timer.id == id && applies(timer)) transform(timer).also { changed = it } else timer
            }
        }
        return changed
    }

    private suspend fun update(transform: (List<CookingTimer>) -> List<CookingTimer>) {
        store.edit { preferences -> preferences[KEY] = json.encodeToString(transform(read(preferences))) }
    }

    private fun read(preferences: Preferences): List<CookingTimer> = preferences[KEY]?.let { text ->
        try {
            json.decodeFromString<List<CookingTimer>>(text)
        } catch (ignored: SerializationException) {
            // A store from an incompatible version: its timers cannot ring any more, so starting empty loses nothing.
            emptyList()
        }
    }.orEmpty()

    private companion object {
        val KEY = stringPreferencesKey("timers")
        val json = Json { ignoreUnknownKeys = true }
    }
}
