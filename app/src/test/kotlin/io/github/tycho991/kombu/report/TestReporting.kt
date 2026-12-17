package io.github.tycho991.kombu.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.tycho991.kombu.data.account.SecretKeySource
import io.github.tycho991.kombu.data.errors.ErrorLogStore
import io.github.tycho991.kombu.data.meals.MealSyncStatus
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.time.Duration.Companion.seconds

/** A software AES key in place of the Android Keystore. */
class SoftwareKey : SecretKeySource {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    override fun getOrCreateKey(): SecretKey = key
}

/** The build and device the reporter's tests report. */
val testSystem = SystemFacts("0.2.0-dev.16", debug = false, "15", 35, "Google", "Pixel 8")

/** A state source with nothing set up, for tests that do not look at the state. */
val emptyState = AppStateSource(
    testSystem,
    { "en-US" },
    flowOf(true),
    flowOf(SyncStatus()),
    flowOf(TaskSyncStatus(null, null, emptyList())),
    flowOf(MealSyncStatus(null, null, null, 0, 0, 0)),
)

/** The reporter's parts on DataStores in [directory], with [github] as GitHub; [close] stops them. */
class TestReporting(
    private val directory: File,
    var now: Long = 1_000L,
    val github: FakeReportGitHub = FakeReportGitHub(),
    private val state: AppStateSource = emptyState,
) {
    private val jobs = mutableListOf<Job>()
    val key = SoftwareKey()
    val errorLog = ErrorLogStore(File(directory, "error-log.json")) { now }

    /** A DataStore on the file [name] in [directory]. */
    fun dataStore(name: String): DataStore<Preferences> {
        val job = SupervisorJob().also(jobs::add)
        return PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(directory, "$name.preferences_pb")
        }
    }

    val reporting: Reporting by lazy {
        Reporting(
            preferences = ReportPreferences(dataStore(REPORT_PREFERENCES_DATASTORE_NAME)),
            account = GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key),
            drafts = ReportDraftStore(dataStore(REPORT_DRAFT_DATASTORE_NAME)),
            github = github,
            errorLog = errorLog,
            state = state,
            clock = { now },
        )
    }

    /**
     * Stops the DataStores and waits for them at most [CLOSE_WAIT]. A Compose test runs its `@After` on the main thread
     * under its own main dispatcher, so a store's last step may wait for the very thread this blocks; an unbounded join
     * then hung the whole test task now and then.
     */
    fun close() {
        jobs.forEach { it.cancel() }
        val joined = runBlocking { withTimeoutOrNull(CLOSE_WAIT) { jobs.joinAll() } }
        if (joined == null) System.err.println("TestReporting: the DataStores did not stop within $CLOSE_WAIT")
    }

    private companion object {
        val CLOSE_WAIT = 5.seconds
    }
}
