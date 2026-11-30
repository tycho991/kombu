package io.github.tycho991.kombu

import io.github.tycho991.kombu.data.account.AccountLocalData
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.sync.SyncRunner

/**
 * The account's local recipes and tasks as signing in and out needs them (design D11 of task-sync): logout counts
 * the unsynced changes of both, and deletes both while no sync runs or starts.
 */
class LocalAccountData(
    private val recipes: RecipeRepository,
    private val tasks: TaskRepository,
    private val sync: SyncControl,
    private val runner: SyncRunner,
) : AccountLocalData {
    override suspend fun unsyncedCount(): Int = recipes.unsyncedCount() + tasks.unsyncedCount()

    override suspend fun clearAll() {
        sync.cancelAll()
        runner.withoutSync {
            recipes.clearAll()
            tasks.clearAll()
        }
    }

    /** The rejected-credentials flag is account-wide and lives with the recipe sync state (design D9). */
    override suspend fun credentialsAccepted() {
        recipes.credentialsAccepted()
    }
}
