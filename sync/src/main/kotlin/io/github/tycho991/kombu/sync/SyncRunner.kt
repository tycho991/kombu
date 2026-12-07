package io.github.tycho991.kombu.sync

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.ProblemKind
import io.github.tycho991.kombu.data.recipes.SyncProblem
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One kind of sync the [SyncRunner] runs: recipes, tasks or meals. */
fun interface SyncJob {
    /** Runs one sync and records its outcome. */
    suspend fun run(): SyncResult
}

/** How one run of the three syncs ended. */
data class RunResult(
    /** The recipe sync's outcome. */
    val recipes: SyncResult,
    /** The task sync's outcome. */
    val tasks: SyncResult,
    /** The meal sync's outcome. */
    val meals: SyncResult,
)

/**
 * Runs the recipe sync, then the task sync, then the meal sync, behind one process-wide lock (design D9 of task-sync,
 * design D6 of meal-plan), so that runs never overlap and logout can delete local data while no run writes. A problem
 * of one sync does not stop the others. Meals come after recipes, so that a meal planned for a just-uploaded recipe
 * finds its Cookbook id in the same run.
 *
 * Every sync that ends with a problem is passed to [record] as an error-log entry (spec error-log, design D7 of
 * in-app-bug-reporter). The task sync covers the shopping lists and the chore list in one run; its problems are
 * recorded with the area shopping, the area that run starts with.
 *
 * @param record stores an error-log entry; it must not throw.
 * @param clock the time in epoch milliseconds, for the entries.
 */
class SyncRunner(
    private val recipes: SyncJob,
    private val tasks: SyncJob,
    private val meals: SyncJob,
    private val record: (ErrorEntry) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /** Runs the three syncs; a run that starts meanwhile waits until this one ended. */
    suspend fun run(): RunResult = lock.withLock {
        val result = RunResult(recipes.run(), tasks.run(), meals.run())
        listOf(Area.RECIPES to result.recipes, Area.SHOPPING to result.tasks, Area.PLAN to result.meals)
            .forEach { (area, outcome) -> if (outcome is SyncResult.Failed) record(outcome.problem.entry(area)) }
        result
    }

    private fun SyncProblem.entry(area: Area): ErrorEntry = when (this) {
        SyncProblem.Offline -> ErrorEntry.problem(ProblemKind.OFFLINE, area, clock())
        is SyncProblem.ServerError -> ErrorEntry.problem(ProblemKind.SERVER_ERROR, area, clock(), statusCode)
        SyncProblem.CredentialsRejected -> ErrorEntry.problem(ProblemKind.CREDENTIALS_REJECTED, area, clock())
        SyncProblem.CookbookMissing -> ErrorEntry.problem(ProblemKind.COOKBOOK_MISSING, area, clock())
        is SyncProblem.CookbookTooOld -> ErrorEntry.problem(ProblemKind.COOKBOOK_TOO_OLD, area, clock())
    }

    /**
     * Runs [block] while no sync runs; a sync that starts meanwhile waits. Logout uses it to delete the local copy
     * without a running sync writing data of the old account back.
     */
    suspend fun <T> withoutSync(block: suspend () -> T): T = lock.withLock { block() }
}
