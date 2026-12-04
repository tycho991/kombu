package io.github.tycho991.kombu.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Gives the [SyncWorker] the process-wide runner; the app's `Application` implements it. */
interface SyncEngineProvider {
    /** The one runner of the process, so that runs never overlap. */
    val syncRunner: SyncRunner
}

/** Runs one sync for WorkManager and maps its outcome to a work result (design D10). */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = resultOf((applicationContext as SyncEngineProvider).syncRunner.run())

    /** The mapping from a sync result to a work result. */
    companion object {
        /** Network and server errors are retried with backoff; rejected credentials and old servers are not. */
        fun resultOf(result: SyncResult): Result = when (result) {
            SyncResult.Success, SyncResult.NotSignedIn -> Result.success()
            is SyncResult.Failed -> if (result.retry) Result.retry() else Result.failure()
        }

        /**
         * Retry if any sync may succeed later, success if all three did, failure otherwise (design D9 of task-sync,
         * design D6 of meal-plan).
         */
        fun resultOf(run: RunResult): Result {
            val results = listOf(resultOf(run.recipes), resultOf(run.tasks), resultOf(run.meals))
            return when {
                Result.retry() in results -> Result.retry()
                results.all { it == Result.success() } -> Result.success()
                else -> Result.failure()
            }
        }
    }
}
