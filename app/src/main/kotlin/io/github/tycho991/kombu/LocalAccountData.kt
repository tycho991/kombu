package io.github.tycho991.kombu

import io.github.tycho991.kombu.data.account.AccountLocalData
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.sync.SyncRunner

/**
 * The account's local recipes, tasks and meals as signing in and out needs them (design D11 of task-sync, design D9
 * of meal-plan): logout counts the unsynced changes of all three, and deletes them and the plan calendar choice
 * while no sync runs or starts.
 */
class LocalAccountData(
    private val recipes: RecipeRepository,
    private val tasks: TaskRepository,
    private val planCalendars: PlanCalendarRepository,
    private val sync: SyncControl,
    private val runner: SyncRunner,
) : AccountLocalData {
    override suspend fun unsyncedCount(): Int =
        recipes.unsyncedCount() + tasks.unsyncedCount() + planCalendars.unsyncedCount()

    override suspend fun clearAll() {
        sync.cancelAll()
        runner.withoutSync {
            recipes.clearAll()
            tasks.clearAll()
            planCalendars.clearAll()
        }
    }

    /** The rejected-credentials flag is account-wide and lives with the recipe sync state (design D9). */
    override suspend fun credentialsAccepted() {
        recipes.credentialsAccepted()
    }
}
