package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.data.account.AccountService
import io.github.tycho991.kombu.data.errors.ErrorLogStore
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealSyncStatus
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.recipes.BrowsePreferences
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.sharing.SharingRepository
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreRepository
import io.github.tycho991.kombu.data.tasks.HouseholdPreferences
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import io.github.tycho991.kombu.report.Reporting
import io.github.tycho991.kombu.stores.StoreDetection
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.tags.NoTagWriter
import io.github.tycho991.kombu.tags.TagWriter
import io.github.tycho991.kombu.timers.CookingTimers
import io.github.tycho991.kombu.ui.household.ChoreCatalogs
import io.github.tycho991.kombu.ui.household.HouseholdRequests
import io.github.tycho991.kombu.ui.recipes.link.LinkImports
import io.github.tycho991.kombu.ui.shopping.ShoppingCatalogs
import io.github.tycho991.kombu.update.AppUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import java.time.ZoneId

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
    /** The meals of the plan (design D5 of meal-plan). */
    val meals: MealRepository,
    /** Which calendar holds the plan (design D8 of meal-plan). */
    val planCalendars: PlanCalendarRepository,
    /** The chores of the chore list (design D5 and D10 of household-chores). */
    val chores: ChoreRepository,
    /** Which task list holds the chores (design D1 of household-chores). */
    val choreLists: ChoreListRepository,
    /** Sharing lists and the plan calendar (design D3 of list-sharing). */
    val sharing: SharingRepository,
    /** The chore starter catalogs, loaded once (design D11 of household-chores). */
    val choreCatalogs: ChoreCatalogs = ChoreCatalogs(),
    /** The starter catalogs, loaded once (design D8 of shopping-suggestions). */
    val catalogs: ShoppingCatalogs = ShoppingCatalogs(),
    /** The stored sync status; tests may replace it to show a state directly. */
    val status: Flow<SyncStatus> = recipes.status(),
    /** The stored task sync status; tests may replace it. */
    val taskStatus: Flow<TaskSyncStatus> = taskLists.status(),
    /** The stored meal sync status; tests may replace it. */
    val mealStatus: Flow<MealSyncStatus> = planCalendars.status(),
    /** The current time in epoch milliseconds, for the shopping list's "Done" window and the plan's today. */
    val clock: () -> Long = System::currentTimeMillis,
    /** The device's time zone, for the plan's days. */
    val zone: () -> ZoneId = ZoneId::systemDefault,
    /** Loading recipe pages and the import through Cookbook (spec recipe-import, design D4 of recipe-from-link). */
    val links: LinkImports,
    /** The updater (spec app-updates); `null` in tests that do not need it. */
    val updates: AppUpdates? = null,
    /** For work that must finish after its screen is gone, such as a removal whose undo offer was cut short. */
    val background: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** Runs a block while no sync runs or starts, such as the undo of a tick (design D5 of household-chores). */
    val withoutSync: suspend (suspend () -> Unit) -> Unit = { it() },
    /** The error log on the device (spec error-log); `null` in tests that do not need it. */
    val errorLog: ErrorLogStore? = null,
    /** The bug reporter; `null` in builds without a report target and in tests that do not need it. */
    val reporting: Reporting? = null,
    /**
     * Scanned tags on their way to the household area (design D3 of chores-by-tag); the app passes its one instance,
     * which outlives a recreated activity as the household view model does.
     */
    val householdRequests: HouseholdRequests = HouseholdRequests(),
    /** Writes chore tags over NFC (design D4 of chores-by-tag); tests pass a fake. */
    val tagWriter: TagWriter = NoTagWriter,
    /** What the household area remembers (design D5 of room-tiles); `null` in tests that do not need it. */
    val household: HouseholdPreferences? = null,
    /** Store detection (spec store-detection); `null` in tests that do not need it. */
    val stores: StoreDetection? = null,
    /** The open sheets and dialogs, which keep an arrival from switching screens (design D6 of store-detection). */
    val busy: BusyScreens = BusyScreens(),
)
