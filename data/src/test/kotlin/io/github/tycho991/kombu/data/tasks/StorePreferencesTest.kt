package io.github.tycho991.kombu.data.tasks

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.github.tycho991.kombu.data.account.TestDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** Task 3.4 of store-detection: the switch, the server, the agreement and the hint, kept on the device. */
class StorePreferencesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = folder.root.resolve("$STORES_DATASTORE_NAME.preferences_pb")

    @Test
    fun theDefaultsAreOffThePublicServerAndNoAgreement() = runTest {
        val store = TestDataStore(file)

        val settings = StorePreferences(store.dataStore).settings.first()

        assertEquals(StoreSettings(), settings)
        assertFalse(settings.enabled)
        assertEquals("https://overpass-api.de/api/interpreter", settings.endpoint)
        assertEquals("overpass-api.de", settings.host)
        assertNull(settings.agreedHost)
        assertFalse(settings.agreed)
        assertFalse(settings.hintAnswered)
        store.close()
    }

    @Test
    fun everyValueSurvivesARestart() = runTest {
        val first = TestDataStore(file)
        StorePreferences(first.dataStore).apply {
            assertTrue(setEndpoint(" https://overpass.example.org/api/interpreter "))
            agree("overpass.example.org")
            setEnabled(true)
            answerHint()
        }
        first.close()

        val second = TestDataStore(file)
        val settings = StorePreferences(second.dataStore).settings.first()
        assertEquals(
            StoreSettings(
                enabled = true,
                endpoint = "https://overpass.example.org/api/interpreter",
                agreedHost = "overpass.example.org",
                hintAnswered = true,
            ),
            settings,
        )
        assertTrue(settings.agreed)
        second.close()
    }

    @Test
    fun theAgreementHoldsOnlyForItsHost() = runTest {
        val store = TestDataStore(file)
        val preferences = StorePreferences(store.dataStore)
        preferences.agree("overpass-api.de")
        assertTrue(preferences.settings.first().agreed)

        preferences.setEndpoint("https://overpass.example.org/api/interpreter")

        assertFalse(preferences.settings.first().agreed)
        preferences.agree("overpass.example.org")
        assertTrue(preferences.settings.first().agreed)
        store.close()
    }

    @Test
    fun onlyHttpsAddressesAreAccepted() = runTest {
        val store = TestDataStore(file)
        val preferences = StorePreferences(store.dataStore)

        assertFalse(preferences.setEndpoint("http://overpass.example.org/api/interpreter"))
        assertFalse(preferences.setEndpoint("overpass"))
        assertFalse(preferences.setEndpoint(""))

        assertEquals(DEFAULT_OVERPASS_ENDPOINT, preferences.settings.first().endpoint)
        assertNull(storeEndpoint("ftp://x.org/"))
        assertEquals("https://x.org/", storeEndpoint("https://x.org")?.toString())
        store.close()
    }

    @Test
    fun turningOffKeepsTheAgreement() = runTest {
        val store = TestDataStore(file)
        val preferences = StorePreferences(store.dataStore)
        preferences.agree("overpass-api.de")
        preferences.setEnabled(true)

        preferences.setEnabled(false)

        val settings = preferences.settings.first()
        assertFalse(settings.enabled)
        assertTrue(settings.agreed)
        store.close()
    }

    @Test
    fun aFailedWriteHoldsForTheSession() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data = flowOf(emptyPreferences())

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IOException("disk full")
        }
        val preferences = StorePreferences(broken)

        preferences.agree("overpass-api.de")
        preferences.setEnabled(true)
        preferences.answerHint()
        preferences.setEndpoint("https://overpass.example.org/")

        assertEquals(
            StoreSettings(true, "https://overpass.example.org/", "overpass-api.de", true),
            preferences.settings.first(),
        )
        assertEquals(StoreSettings(), StorePreferences(broken).settings.first())
    }

    @Test
    fun anUnreadableFileGivesTheDefaults() = runTest {
        val unreadable = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("unreadable") }

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IOException("unreadable")
        }

        assertEquals(StoreSettings(), StorePreferences(unreadable).settings.first())
    }
}
