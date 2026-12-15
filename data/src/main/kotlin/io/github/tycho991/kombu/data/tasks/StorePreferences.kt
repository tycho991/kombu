package io.github.tycho991.kombu.data.tasks

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

/** Name of the DataStore file that holds the store detection settings (design D7 of store-detection). */
const val STORES_DATASTORE_NAME = "stores"

/** The public Overpass server of the OpenStreetMap community, the default server for shop lookups. */
const val DEFAULT_OVERPASS_ENDPOINT = "https://overpass-api.de/api/interpreter"

/** The store detection settings of this device (design D7 of store-detection). */
data class StoreSettings(
    /** Whether the user turned store detection on. */
    val enabled: Boolean = false,
    /** The address of the Overpass server Kombu asks for shops. */
    val endpoint: String = DEFAULT_OVERPASS_ENDPOINT,
    /** The host the user agreed to send rounded positions to, or `null` before any agreement. */
    val agreedHost: String? = null,
    /** Whether the user answered the hint in the shopping list, with either answer. */
    val hintAnswered: Boolean = false,
) {
    /** The host of [endpoint], which the agreement question names. */
    val host: String get() = endpoint.toHttpUrlOrNull()?.host ?: endpoint

    /** Whether the user agreed to lookups at the current server: an agreement holds for its host only. */
    val agreed: Boolean get() = agreedHost != null && agreedHost == host
}

/**
 * The server address [text] when it is one Kombu accepts (spec "OpenStreetMap server"): an `https` URL. Anything else
 * gives `null`.
 */
fun storeEndpoint(text: String): HttpUrl? = text.trim().toHttpUrlOrNull()?.takeIf { it.isHttps }

/**
 * What store detection remembers on this device (design D7 of store-detection). A write that fails is held for the
 * session, so the app behaves as the user chose until the next start.
 */
class StorePreferences(private val dataStore: DataStore<Preferences>) {
    /** The values set since the app started, also when storing them failed. */
    private val session = MutableStateFlow(SessionValues())

    /**
     * The settings. A file that cannot be read gives the defaults, so that detection stays off and no position is
     * ever sent without an agreement that can be read.
     */
    val settings: Flow<StoreSettings> =
        combine(
            dataStore.data.catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error },
            session,
        ) { stored, now ->
            StoreSettings(
                enabled = now.enabled ?: stored[ENABLED] ?: false,
                endpoint = now.endpoint ?: stored[ENDPOINT] ?: DEFAULT_OVERPASS_ENDPOINT,
                agreedHost = now.agreedHost ?: stored[AGREED_HOST],
                hintAnswered = now.hintAnswered ?: stored[HINT_ANSWERED] ?: false,
            )
        }.distinctUntilChanged()

    /** Turns store detection on or off. Turning it off keeps the agreement and the links of stores to lists. */
    suspend fun setEnabled(enabled: Boolean) {
        session.update { it.copy(enabled = enabled) }
        write { it[ENABLED] = enabled }
    }

    /** Records that the user agreed to lookups at [host]. */
    suspend fun agree(host: String) {
        session.update { it.copy(agreedHost = host) }
        write { it[AGREED_HOST] = host }
    }

    /**
     * Sets the server to [text] when [storeEndpoint] accepts it and returns whether it did; otherwise the previous
     * address stays. An agreement for another host no longer counts (spec "OpenStreetMap server").
     */
    suspend fun setEndpoint(text: String): Boolean {
        val url = storeEndpoint(text)?.toString() ?: return false
        session.update { it.copy(endpoint = url) }
        write { it[ENDPOINT] = url }
        return true
    }

    /** Records that the user answered the hint in the shopping list, so that it does not come back. */
    suspend fun answerHint() {
        session.update { it.copy(hintAnswered = true) }
        write { it[HINT_ANSWERED] = true }
    }

    private suspend fun write(change: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit(change)
        } catch (_: IOException) {
            // The session keeps the value until the next start; see the class documentation.
        }
    }

    private data class SessionValues(
        val enabled: Boolean? = null,
        val endpoint: String? = null,
        val agreedHost: String? = null,
        val hintAnswered: Boolean? = null,
    )

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val ENDPOINT = stringPreferencesKey("endpoint")
        val AGREED_HOST = stringPreferencesKey("agreed_host")
        val HINT_ANSWERED = booleanPreferencesKey("hint_answered")
    }
}
