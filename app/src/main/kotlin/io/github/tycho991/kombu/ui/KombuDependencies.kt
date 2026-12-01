package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.data.account.AccountService
import io.github.tycho991.kombu.data.recipes.BrowsePreferences
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.timers.CookingTimers
import io.github.tycho991.kombu.ui.shopping.ShoppingCatalogs
import io.github.tycho991.kombu.update.AppUpdates
import kotlinx.coroutines.flow.Flow

/** What the UI needs from the rest of the app; tests pass fakes and an in-memory database. */
class KombuDependencies(
    val accounts: AccountService,
    val recipes: RecipeRepository,
    val browse: BrowsePreferences,
    val sync: SyncControl,
    /** The cooking timers (design D5 of cooking-mode). */
    val timers: CookingTimers,
    /** The tasks of the chosen lists (design D8 of shopping-list). */
    val tasks: TaskRepository,
    /** Which task lists Kombu uses. */
    val taskLists: TaskListRepository,
    /** The area and the list used last. */
    val shopping: ShoppingPreferences,
    /** The starter catalogs, loaded once (design D8 of shopping-suggestions). */
    val catalogs: ShoppingCatalogs = ShoppingCatalogs(),
    /** The stored sync status; tests may replace it to show a state directly. */
    val status: Flow<SyncStatus> = recipes.status(),
    /** The stored task sync status; tests may replace it. */
    val taskStatus: Flow<TaskSyncStatus> = taskLists.status(),
    /** The current time in epoch milliseconds, for the shopping list's "Done" window. */
    val clock: () -> Long = System::currentTimeMillis,
    /** The updater (spec app-updates); `null` in tests that do not need it. */
    val updates: AppUpdates? = null,
)
