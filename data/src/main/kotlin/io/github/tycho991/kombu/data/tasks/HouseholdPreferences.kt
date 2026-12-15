package io.github.tycho991.kombu.data.tasks

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Name of the DataStore file that holds the household area's preferences (design D5 of room-tiles). */
const val HOUSEHOLD_DATASTORE_NAME = "household"

/** What the household area remembers on this device (design D5 of room-tiles). */
class HouseholdPreferences(private val dataStore: DataStore<Preferences>) {
    /** Whether the hint was dismissed since the app started, also when storing that failed. */
    private val dismissedNow = MutableStateFlow(false)

    /**
     * Whether the hint about swiping a chore was dismissed; `false` before. A file that cannot be read emits nothing,
     * so that the hint never shows for a user who may have dismissed it.
     */
    val swipeHintSeen: Flow<Boolean> =
        combine(
            dataStore.data
                .catch { error -> if (error !is IOException) throw error }
                .map { it[SWIPE_HINT_SEEN] ?: false },
            dismissedNow,
        ) { stored, now -> stored || now }
            .distinctUntilChanged()

    /**
     * Remembers that the hint about swiping was dismissed. A write that fails is dropped: the hint then comes back on
     * the next start, which is harmless (design D5 of room-tiles); until then it stays hidden.
     */
    suspend fun dismissSwipeHint() {
        dismissedNow.value = true
        try {
            dataStore.edit { it[SWIPE_HINT_SEEN] = true }
        } catch (_: IOException) {
            // Nothing is lost but the dismissal; see above.
        }
    }

    private companion object {
        val SWIPE_HINT_SEEN = booleanPreferencesKey("swipe_hint_seen")
    }
}
