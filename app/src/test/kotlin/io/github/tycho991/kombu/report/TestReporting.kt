package io.github.tycho991.kombu.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.tycho991.kombu.data.account.SecretKeySource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A software AES key in place of the Android Keystore. */
class SoftwareKey : SecretKeySource {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    override fun getOrCreateKey(): SecretKey = key
}

/** DataStores in [directory] for the reporter's tests; [close] stops them. */
class TestReporting(private val directory: File, var now: Long = 1_000L) {
    private val jobs = mutableListOf<Job>()
    val key = SoftwareKey()

    /** A DataStore on the file [name] in [directory]. */
    fun dataStore(name: String): DataStore<Preferences> {
        val job = SupervisorJob().also(jobs::add)
        return PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(directory, "$name.preferences_pb")
        }
    }

    val reporting: Reporting by lazy {
        Reporting(
            ReportPreferences(dataStore(REPORT_PREFERENCES_DATASTORE_NAME)),
            GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key),
            clock = { now },
        )
    }

    fun close() = runBlocking { jobs.forEach { it.cancelAndJoin() } }
}
