package io.github.tycho991.kombu.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Name of the DataStore file with the reporter switch and the time of the last crash that was prompted. */
const val REPORT_PREFERENCES_DATASTORE_NAME = "report_preferences"

/**
 * The reporter switch, off by default (spec bug-reporting, "Turning the reporter on"), and the time of the newest
 * crash Kombu has already asked about (design D9 of in-app-bug-reporter). A file that cannot be read gives the
 * defaults.
 */
class ReportPreferences(private val dataStore: DataStore<Preferences>) {
    private val data: Flow<Preferences> =
        dataStore.data.catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }

    /** Whether the reporter is on. */
    val enabled: Flow<Boolean> = data.map { it[ENABLED] ?: false }.distinctUntilChanged()

    /** The time of the newest crash that was prompted, in epoch milliseconds, or `null`. */
    val promptedCrashAt: Flow<Long?> = data.map { it[PROMPTED_CRASH_AT] }.distinctUntilChanged()

    /**
     * Turns the reporter [on] or off. Turning it on at [now] counts every crash before as prompted, so that a crash
     * from while the reporter was off never prompts (spec bug-reporting, "Crash prompt at the next start").
     */
    suspend fun setEnabled(on: Boolean, now: Long) {
        dataStore.edit { preferences ->
            if (on && preferences[ENABLED] != true) preferences[PROMPTED_CRASH_AT] = now
            preferences[ENABLED] = on
        }
    }

    /** Stores that the crash at [time] was prompted. */
    suspend fun setPromptedCrashAt(time: Long) {
        dataStore.edit { it[PROMPTED_CRASH_AT] = time }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val PROMPTED_CRASH_AT = longPreferencesKey("prompted_crash_at")
    }
}
