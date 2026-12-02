package io.github.tycho991.kombu.update

import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.File
import java.io.IOException

/** A downloaded and verified update, waiting to be installed. */
data class ReadyUpdate(val version: ReleaseVersion, val file: File)

/**
 * When an install session was made: on the [wall] clock, in [elapsed] time since boot, and in which [boot]. Within the
 * same boot the age comes from the elapsed time, which a change of the clock does not move. A [boot] of [UNKNOWN_BOOT]
 * is never taken for the same boot while the clock goes forward; once the clock went back, it may be the same boot.
 */
data class SessionTime(val wall: Long, val elapsed: Long, val boot: Int) {
    /**
     * The age at [now]. Within the same boot it is the time since boot that passed. After a restart it is the wall
     * clock, but at least the time since this boot, which surely passed. Otherwise it is the wall clock, or, when the
     * clock went back, the time since boot that passed, as it may be the same boot. When the clock went back the age is
     * never too high, so a waiting confirmation is not ended early, and it still grows, so a stuck session is replaced
     * in time.
     */
    fun age(now: SessionTime): Long {
        val byClock = now.wall - wall
        return when {
            sameBoot(now) -> now.elapsed - elapsed
            otherBoot(now) -> maxOf(byClock, now.elapsed)
            byClock >= 0 -> byClock
            else -> now.elapsed - elapsed
        }
    }

    private fun sameBoot(now: SessionTime) = boot != UNKNOWN_BOOT && boot == now.boot && now.elapsed >= elapsed

    private fun otherBoot(now: SessionTime): Boolean {
        val bothKnown = boot != UNKNOWN_BOOT && now.boot != UNKNOWN_BOOT
        return now.elapsed < elapsed || (bothKnown && boot != now.boot)
    }

    companion object {
        /** The boot of a time whose boot count could not be read. */
        const val UNKNOWN_BOOT = -1
    }
}

/** The confirmation Android asked for in [session], an install of [version], kept as an intent [uri]. */
data class KeptConfirmation(val session: Int, val version: ReleaseVersion, val uri: String)

/** The updater's settings and state (design D4 of app-updates), in the DataStore `updates`. */
class UpdatePreferences(private val store: DataStore<Preferences>) {
    /**
     * The stored values; a read error is retried a few times, then thrown, so that a read under the update lock
     * never hangs. No default is emitted meanwhile: "on" by default must not stand in for an "off" that cannot be
     * read. Lasting observers use [keepObserving].
     */
    private val data: Flow<Preferences> = store.data.retryWhen { cause, attempt ->
        (cause is IOException && attempt < READ_RETRIES).also { if (it) delay(READ_RETRY_MILLIS) }
    }

    /** Whether Kombu looks for updates by itself; on by default (spec "Version and update controls"). */
    val automatic: Flow<Boolean> = data.map { it[AUTOMATIC] ?: true }

    /** The channel Kombu follows; Stable by default (spec "Update channel"). */
    val channel: Flow<ReleaseChannel> = data.map { preferences ->
        ReleaseChannel.entries.firstOrNull { it.name == preferences[CHANNEL] } ?: ReleaseChannel.STABLE
    }

    /** The update that is ready to install, if any. */
    val ready: Flow<ReadyUpdate?> = data.map { preferences ->
        val version = preferences[READY_VERSION]?.let(ReleaseVersion::parse)
        val file = preferences[READY_FILE]
        if (version != null && file != null) ReadyUpdate(version, File(file)) else null
    }

    /** The version Android refused to install, which automatic checks skip (design D5). */
    val rejected: Flow<ReleaseVersion?> = data.map { it[REJECTED]?.let(ReleaseVersion::parse) }

    /** Turns automatic updates on or off. */
    suspend fun setAutomatic(on: Boolean) {
        store.edit { it[AUTOMATIC] = on }
    }

    /** Follows [channel] from the next check on. */
    suspend fun setChannel(channel: ReleaseChannel) {
        store.edit { it[CHANNEL] = channel.name }
    }

    /** Remembers [update] as ready to install; a manual retry of the rejected version lifts the rejection. */
    suspend fun setReady(update: ReadyUpdate) {
        store.edit {
            if (it[REJECTED] == update.version.toString()) it.remove(REJECTED)
            it[READY_VERSION] = update.version.toString()
            it[READY_FILE] = update.file.path
        }
    }

    /** Forgets the ready update; the caller deletes its file. */
    suspend fun clearReady() {
        store.edit {
            it.remove(READY_VERSION)
            it.remove(READY_FILE)
        }
    }

    /** The latest install session Kombu committed; results of other sessions are ignored. */
    val session: Flow<Int?> = data.map { it[SESSION] }

    /** The confirmation Android asked for, as an intent URI, with the session it belongs to. */
    val confirmation: Flow<KeptConfirmation?> = data.map { preferences ->
        val session = preferences[CONFIRMATION_SESSION]
        val version = preferences[CONFIRMATION_VERSION]?.let(ReleaseVersion::parse)
        val uri = preferences[CONFIRMATION]
        if (session != null && version != null && uri != null) KeptConfirmation(session, version, uri) else null
    }

    /** Remembers [confirmation]. */
    suspend fun setConfirmation(confirmation: KeptConfirmation) {
        store.edit {
            it[CONFIRMATION_SESSION] = confirmation.session
            it[CONFIRMATION_VERSION] = confirmation.version.toString()
            it[CONFIRMATION] = confirmation.uri
        }
    }

    /**
     * When the latest install session was made, or null when none was recorded. A time stored with the wall clock alone
     * has an unknown boot, so its age comes from the wall clock.
     */
    val sessionMade: Flow<SessionTime?> = data.map { preferences ->
        preferences[SESSION_MADE]?.let { wall ->
            val elapsed = preferences[SESSION_MADE_ELAPSED]
            SessionTime(
                wall = wall,
                elapsed = elapsed ?: 0,
                boot = elapsed?.let { preferences[SESSION_BOOT] } ?: SessionTime.UNKNOWN_BOOT,
            )
        }
    }

    /** Remembers [id] as the latest install session, made at [made]. */
    suspend fun setSession(id: Int, made: SessionTime) {
        store.edit {
            it[SESSION] = id
            it[SESSION_MADE] = made.wall
            it[SESSION_MADE_ELAPSED] = made.elapsed
            it[SESSION_BOOT] = made.boot
        }
    }

    /** Forgets the confirmation of [session], once a result for it arrived. */
    suspend fun clearConfirmation(session: Int) {
        store.edit {
            if (it[CONFIRMATION_SESSION] == session) {
                it.remove(CONFIRMATION_SESSION)
                it.remove(CONFIRMATION_VERSION)
                it.remove(CONFIRMATION)
            }
        }
    }

    /** Forgets the ready update and skips [version] on automatic checks from now on. */
    suspend fun reject(version: ReleaseVersion) {
        store.edit {
            it.remove(READY_VERSION)
            it.remove(READY_FILE)
            it[REJECTED] = version.toString()
        }
    }

    /**
     * The version that ran last, as [takeVersionChange] stored it; `null` before the first start. Only for tests, which
     * must read it without storing it: the app learns of an update through [takeVersionChange] alone.
     */
    @VisibleForTesting
    val lastRun: Flow<String?> = data.map { it[LAST_RUN] }

    /**
     * Stores [current] as the version that ran last and returns it when a different version ran before, so that
     * Kombu says once that it was updated (spec "After an update"). Returns `null` on a first start.
     */
    suspend fun takeVersionChange(current: String): String? {
        val before = data.first()[LAST_RUN]
        if (before != current) store.edit { it[LAST_RUN] = current }
        return current.takeIf { before != null && before != current }
    }

    /** What a damaged store starts over with. */
    companion object {
        /** Automatic updates off: the user's choice cannot be read, and "on" must not stand in for an "off". */
        val AFTER_DAMAGE: Preferences get() = preferencesOf(AUTOMATIC to false)

        private const val READ_RETRY_MILLIS = 200L
        private const val READ_RETRIES = 3L

        private val AUTOMATIC = booleanPreferencesKey("automatic")
        private val CHANNEL = stringPreferencesKey("channel")
        private val READY_VERSION = stringPreferencesKey("ready_version")
        private val READY_FILE = stringPreferencesKey("ready_file")
        private val REJECTED = stringPreferencesKey("rejected")
        private val LAST_RUN = stringPreferencesKey("last_run_version")
        private val SESSION = intPreferencesKey("session")
        private val SESSION_MADE = longPreferencesKey("session_made")
        private val SESSION_MADE_ELAPSED = longPreferencesKey("session_made_elapsed")
        private val SESSION_BOOT = intPreferencesKey("session_boot")
        private val CONFIRMATION_SESSION = intPreferencesKey("confirmation_session")
        private val CONFIRMATION = stringPreferencesKey("confirmation")
        private val CONFIRMATION_VERSION = stringPreferencesKey("confirmation_version")
    }
}

/**
 * This flow, resumed after a storage error instead of ending, for observers that must keep working, such as the
 * switch for automatic updates and the account screen.
 */
fun <T> Flow<T>.keepObserving(): Flow<T> = retryWhen { cause, _ ->
    (cause is IOException).also { if (it) delay(OBSERVE_RETRY_MILLIS) }
}

private const val OBSERVE_RETRY_MILLIS = 1_000L
