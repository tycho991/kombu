package io.github.tycho991.kombu.sync

import android.app.Application
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.tycho991.kombu.cookbookclient.CookbookClient
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** An application that gives the worker an engine, like the app's own `Application` does. */
class TestSyncApplication :
    Application(),
    SyncEngineProvider {
    val store = InMemoryRecipeStore()
    var signedIn = false
    private val recipes =
        SyncEngine(CookbookClient(OkHttpClient()), store, {
            NextcloudCredentials(ServerAddress.of("https://cloud.example.com".toHttpUrl()), "alex", "secret")
                .takeIf { signedIn }
        })
    override val syncRunner: SyncRunner = SyncRunner(recipes, { SyncResult.NotSignedIn }, { SyncResult.NotSignedIn })
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSyncApplication::class)
class SyncWorkerTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestSyncApplication

    @Test
    fun mapsEverySyncResult() {
        val cases =
            mapOf(
                SyncResult.Success to ListenableWorker.Result.success(),
                SyncResult.NotSignedIn to ListenableWorker.Result.success(),
                SyncResult.Failed(SyncProblem.Offline) to ListenableWorker.Result.retry(),
                SyncResult.Failed(SyncProblem.ServerError(503)) to ListenableWorker.Result.retry(),
                SyncResult.Failed(SyncProblem.CredentialsRejected) to ListenableWorker.Result.failure(),
                SyncResult.Failed(SyncProblem.CookbookMissing) to ListenableWorker.Result.failure(),
                SyncResult.Failed(SyncProblem.CookbookTooOld("0.10.2")) to ListenableWorker.Result.failure(),
            )
        cases.forEach { (result, expected) -> assertEquals(result.toString(), expected, SyncWorker.resultOf(result)) }
    }

    @Test
    fun combinesTheRecipeTaskAndMealResults() {
        val success = SyncResult.Success
        val offline = SyncResult.Failed(SyncProblem.Offline)
        val missing = SyncResult.Failed(SyncProblem.CookbookMissing)
        val rejected = SyncResult.Failed(SyncProblem.CredentialsRejected)
        val cases =
            mapOf(
                RunResult(success, success, success) to ListenableWorker.Result.success(),
                RunResult(SyncResult.NotSignedIn, success, success) to ListenableWorker.Result.success(),
                RunResult(offline, success, success) to ListenableWorker.Result.retry(),
                RunResult(success, SyncResult.Failed(SyncProblem.ServerError(502)), success) to
                    ListenableWorker.Result.retry(),
                RunResult(missing, offline, success) to ListenableWorker.Result.retry(),
                RunResult(missing, success, success) to ListenableWorker.Result.failure(),
                RunResult(success, rejected, rejected) to ListenableWorker.Result.failure(),
                // A network failure of the meal sync alone is retried (design D6 of meal-plan).
                RunResult(success, success, offline) to ListenableWorker.Result.retry(),
                RunResult(missing, success, offline) to ListenableWorker.Result.retry(),
                RunResult(success, success, rejected) to ListenableWorker.Result.failure(),
            )
        cases.forEach { (run, expected) -> assertEquals(run.toString(), expected, SyncWorker.resultOf(run)) }
    }

    @Test
    fun runsTheEngineOfTheApplication() = runTest {
        val worker = TestListenableWorkerBuilder<SyncWorker>(app).build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())

        app.signedIn = true
        app.store.recordProblem(SyncProblem.CredentialsRejected)
        assertEquals(ListenableWorker.Result.failure(), worker.doWork())
    }
}
