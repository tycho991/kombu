package io.github.tycho991.kombu.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One kind of sync the [SyncRunner] runs: recipes or tasks. */
fun interface SyncJob {
    /** Runs one sync and records its outcome. */
    suspend fun run(): SyncResult
}

/** How one run of both syncs ended. */
data class RunResult(
    /** The recipe sync's outcome. */
    val recipes: SyncResult,
    /** The task sync's outcome. */
    val tasks: SyncResult,
)

/**
 * Runs the recipe sync, then the task sync, behind one process-wide lock (design D9 of task-sync), so that runs
 * never overlap and logout can delete local data while no run writes. A problem of one sync does not stop the other.
 */
class SyncRunner(private val recipes: SyncJob, private val tasks: SyncJob) {
    private val lock = Mutex()

    /** Runs both syncs; a run that starts meanwhile waits until this one ended. */
    suspend fun run(): RunResult = lock.withLock { RunResult(recipes.run(), tasks.run()) }

    /**
     * Runs [block] while no sync runs; a sync that starts meanwhile waits. Logout uses it to delete the local copy
     * without a running sync writing data of the old account back.
     */
    suspend fun <T> withoutSync(block: suspend () -> T): T = lock.withLock { block() }
}
