package io.github.tycho991.kombu

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.WorkManager
import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.cookbookclient.CookbookClient
import io.github.tycho991.kombu.data.account.ACCOUNT_DATASTORE_NAME
import io.github.tycho991.kombu.data.account.AccountRepository
import io.github.tycho991.kombu.data.account.AccountService
import io.github.tycho991.kombu.data.account.AndroidKeystoreKeySource
import io.github.tycho991.kombu.data.account.CredentialStore
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.account.RemoteAccountApi
import io.github.tycho991.kombu.data.errors.ErrorLogStore
import io.github.tycho991.kombu.data.meals.CalDavPlanCalendarsApi
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.RoomMealStore
import io.github.tycho991.kombu.data.meals.RoomRecipeIds
import io.github.tycho991.kombu.data.recipes.BROWSE_DATASTORE_NAME
import io.github.tycho991.kombu.data.recipes.BrowsePreferences
import io.github.tycho991.kombu.data.recipes.ImageStore
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.RoomRecipeStore
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.sharing.CalDavSharingApi
import io.github.tycho991.kombu.data.sharing.SharingRepository
import io.github.tycho991.kombu.data.tasks.CalDavTaskListsApi
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreRepository
import io.github.tycho991.kombu.data.tasks.HOUSEHOLD_DATASTORE_NAME
import io.github.tycho991.kombu.data.tasks.HouseholdPreferences
import io.github.tycho991.kombu.data.tasks.RoomTaskStore
import io.github.tycho991.kombu.data.tasks.SHOPPING_DATASTORE_NAME
import io.github.tycho991.kombu.data.tasks.STORES_DATASTORE_NAME
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.StoreLinkRepository
import io.github.tycho991.kombu.data.tasks.StorePreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.githubclient.GitHubClient
import io.github.tycho991.kombu.nextcloudauth.KOMBU_USER_AGENT
import io.github.tycho991.kombu.nextcloudauth.NextcloudAuthClient
import io.github.tycho991.kombu.report.AppStateSource
import io.github.tycho991.kombu.report.GITHUB_ACCOUNT_DATASTORE_NAME
import io.github.tycho991.kombu.report.GITHUB_KEY_ALIAS
import io.github.tycho991.kombu.report.GitHubAccountStore
import io.github.tycho991.kombu.report.GitHubReportBackend
import io.github.tycho991.kombu.report.REPORT_DRAFT_DATASTORE_NAME
import io.github.tycho991.kombu.report.REPORT_PREFERENCES_DATASTORE_NAME
import io.github.tycho991.kombu.report.ReportDraftStore
import io.github.tycho991.kombu.report.ReportPreferences
import io.github.tycho991.kombu.report.Reporting
import io.github.tycho991.kombu.report.SystemFacts
import io.github.tycho991.kombu.stores.AndroidLocationSource
import io.github.tycho991.kombu.stores.FileShopBlockStore
import io.github.tycho991.kombu.stores.OverpassShopSource
import io.github.tycho991.kombu.stores.StoreDetection
import io.github.tycho991.kombu.stores.StoreDetector
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.sync.SyncEngine
import io.github.tycho991.kombu.sync.SyncRunner
import io.github.tycho991.kombu.sync.SyncScheduler
import io.github.tycho991.kombu.sync.meals.MealSyncEngine
import io.github.tycho991.kombu.sync.tasks.TaskSyncEngine
import io.github.tycho991.kombu.timers.AndroidTimerSystem
import io.github.tycho991.kombu.timers.CookingTimers
import io.github.tycho991.kombu.timers.TIMERS_DATASTORE_NAME
import io.github.tycho991.kombu.timers.currentBoot
import io.github.tycho991.kombu.ui.household.HouseholdRequests
import io.github.tycho991.kombu.ui.recipes.link.LinkImports
import io.github.tycho991.kombu.ui.shopping.ShoppingCatalogs
import io.github.tycho991.kombu.update.AppUpdates
import io.github.tycho991.kombu.update.AppUse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** The app's shared objects, created once per process (design D11 of nextcloud-login, D10 of recipe-sync). */
class AppContainer(context: Context, use: AppUse = AppUse()) {
    /** The HTTP client for every Nextcloud request; it sends Kombu's user agent and logs nothing. */
    val httpClient: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(
                Interceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", KOMBU_USER_AGENT).build())
                },
            ).build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database: KombuDatabase = KombuDatabase.open(context)
    private val images = ImageStore(File(context.noBackupFilesDir, RECIPE_IMAGE_DIRECTORY))

    /** The error log on the device, recorded whether or not the reporter is on (spec error-log). */
    val errorLog: ErrorLogStore = errorLogStore(context)

    /** The local recipe copy; its images live in the no-backup directory (design D8). */
    val recipes: RecipeRepository = RecipeRepository(database, images)

    /** The area and the shopping list used last (design D1 of shopping-list). */
    val shopping: ShoppingPreferences =
        ShoppingPreferences(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(SHOPPING_DATASTORE_NAME) },
            ),
        )

    /** The starter catalogs of the shopping list, loaded once (design D8 of shopping-suggestions). */
    val catalogs: ShoppingCatalogs = ShoppingCatalogs()

    /** What the household area remembers, such as the dismissed swipe hint (design D5 of room-tiles). */
    val household: HouseholdPreferences =
        HouseholdPreferences(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(HOUSEHOLD_DATASTORE_NAME) },
            ),
        )

    /** The settings of store detection: switch, server, agreement and hint (design D7 of store-detection). */
    val storePreferences: StorePreferences =
        StorePreferences(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(STORES_DATASTORE_NAME) },
            ),
        )

    /** The links of stores to shopping lists (design D2 of store-detection). */
    val storeLinks: StoreLinkRepository by lazy { StoreLinkRepository(database, tasks) }

    /** Store detection while Kombu is in the foreground (design D5 of store-detection). */
    val stores: StoreDetection by lazy {
        val location = AndroidLocationSource(context)
        StoreDetection(
            detector = StoreDetector(
                settings = storePreferences.settings,
                linked = storeLinks.linkedStores(),
                location = location,
                shops = OverpassShopSource(httpClient),
                stored = FileShopBlockStore(File(context.noBackupFilesDir, SHOP_BLOCKS_FILE)),
                now = SystemClock::elapsedRealtime,
            ),
            preferences = storePreferences,
            links = storeLinks,
            location = location,
        )
    }

    /** The recipe list's sort order (design D7 of recipe-browse-edit). */
    val browse: BrowsePreferences =
        BrowsePreferences(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(BROWSE_DATASTORE_NAME) },
            ),
        )

    /**
     * The running cooking timers (design D5 of cooking-mode). Timers from before a reboot are dropped at start,
     * because their alarms are gone.
     */
    val timers: CookingTimers =
        CookingTimers(
            store = PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(TIMERS_DATASTORE_NAME) },
            ),
            system = AndroidTimerSystem(context),
            boot = { currentBoot(context) },
        ).also { scope.launch { it.dropStale() } }

    /** Starts and stops syncs through WorkManager. */
    val sync: SyncControl = SyncScheduler(WorkManager.getInstance(context))

    private val calDav = CalDavClient(httpClient)

    /** The tasks of the chosen task lists (design D4 of task-sync); the shopping list will show them. */
    val tasks: TaskRepository = TaskRepository(database)

    /** Which task lists Kombu uses on this device (design D3 of task-sync). */
    val taskLists: TaskListRepository =
        TaskListRepository(database, CalDavTaskListsApi(calDav) { accounts.account.first() })

    /** The chores of the chore list (design D5 of household-chores). */
    val chores: ChoreRepository = ChoreRepository(database)

    /** Which task list holds the chores (design D1 of household-chores). */
    val choreLists: ChoreListRepository =
        ChoreListRepository(database, CalDavTaskListsApi(calDav) { accounts.account.first() })

    /** Sharing lists and the plan calendar with other accounts (design D1 and D3 of list-sharing). */
    val sharing: SharingRepository =
        SharingRepository(database, CalDavSharingApi(calDav) { accounts.account.first() }, recipes)

    /** The meals of the plan (design D5 of meal-plan); servings are written in the app's language. */
    val meals: MealRepository =
        MealRepository(
            database,
            { context.resources.getQuantityString(R.plurals.meal_servings_event, it, it) },
            { accounts.account.first()?.server?.url },
        )

    /** Which calendar holds the plan (design D8 of meal-plan). */
    val planCalendars: PlanCalendarRepository =
        PlanCalendarRepository(database, CalDavPlanCalendarsApi(calDav) { accounts.account.first() })

    /** The one sync runner of the process, for recipes, tasks and meals; the sync worker gets it through the app. */
    val syncRunner: SyncRunner =
        SyncRunner(
            SyncEngine(CookbookClient(httpClient), RoomRecipeStore(database, images), { accounts.account.first() }),
            TaskSyncEngine(
                calDav,
                RoomTaskStore(database),
                recipes,
                { accounts.account.first() },
                // The account is created after the runner; the chore sync reaches it only while it runs.
                object : DisplayNameSource {
                    override suspend fun storedDisplayName(): String? = accounts.storedDisplayName()

                    override suspend fun refreshDisplayName() = accounts.refreshDisplayName()
                },
            ),
            MealSyncEngine(
                calDav,
                RoomMealStore(database),
                recipes,
                { accounts.account.first() },
                RoomRecipeIds(database),
            ),
            record = { errorLog.record(it) },
        )

    /** On logout, no sync may run or start while recipes and tasks are deleted (design D11 of task-sync). */
    private val accountData = LocalAccountData(recipes, tasks, planCalendars, sync, syncRunner)

    /** Signing in and out. */
    val accounts: AccountService =
        AccountRepository(
            api = RemoteAccountApi(NextcloudAuthClient(httpClient), CookbookClient(httpClient)),
            store =
            CredentialStore(
                dataStore =
                PreferenceDataStoreFactory.create(
                    produceFile = { context.preferencesDataStoreFile(ACCOUNT_DATASTORE_NAME) },
                ),
                keySource = AndroidKeystoreKeySource(),
            ),
            localData = accountData,
        )

    /**
     * The bug reporter, only in builds with a report target (design D11 of in-app-bug-reporter). Its GitHub sign-in
     * is apart from the Nextcloud account (design D3).
     */
    val reporting: Reporting? = if (BuildConfig.REPORTER) reporting(context) else null

    private fun reporting(context: Context): Reporting = Reporting(
        preferences = ReportPreferences(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(REPORT_PREFERENCES_DATASTORE_NAME) },
            ),
        ),
        account = GitHubAccountStore(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(GITHUB_ACCOUNT_DATASTORE_NAME) },
            ),
            AndroidKeystoreKeySource(GITHUB_KEY_ALIAS),
        ),
        drafts = ReportDraftStore(
            PreferenceDataStoreFactory.create(
                produceFile = { context.preferencesDataStoreFile(REPORT_DRAFT_DATASTORE_NAME) },
            ),
        ),
        github = GitHubReportBackend(
            GitHubClient(httpClient),
            BuildConfig.REPORT_CLIENT_ID,
            BuildConfig.REPORT_REPOSITORY,
        ),
        errorLog = errorLog,
        state = AppStateSource(
            SystemFacts(
                version = BuildConfig.VERSION_NAME,
                debug = BuildConfig.DEBUG,
                androidRelease = Build.VERSION.RELEASE,
                apiLevel = Build.VERSION.SDK_INT,
                manufacturer = Build.MANUFACTURER,
                model = Build.MODEL,
            ),
            language = { context.resources.configuration.locales[0].toLanguageTag() },
            signedIn = accounts.account.map { it != null },
            recipes = recipes.status(),
            tasks = taskLists.status(),
            meals = planCalendars.status(),
        ),
    )

    /** Loading recipe pages and asking Cookbook to import them (designs D3–D5 of recipe-from-link). */
    val links: LinkImports = AndroidLinkImports(context, httpClient, accounts)

    /**
     * Scanned tags on their way to the household area (design D3 of chores-by-tag). One for the whole app, because
     * the household view model outlives a recreated activity and keeps listening to it.
     */
    val householdRequests: HouseholdRequests = HouseholdRequests()

    /** The updater of release builds (spec app-updates); it follows the switch for automatic updates. */
    val updates: AppUpdates = AppUpdates.create(context, httpClient, timers, use).also { it.start(scope, use) }

    init {
        // App start, login and a new login to the same account sync at once and then hourly; logout stops it.
        scope.launch {
            accounts.account.distinctUntilChanged().collect { account ->
                if (account != null) sync.start() else sync.cancelAll()
            }
        }
        // Every local change leads to a sync shortly after.
        scope.launch {
            recipes
                .status()
                .map { it.localChangeSeq }
                .distinctUntilChanged()
                .drop(1)
                .collect { sync.afterLocalChange() }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_SECONDS = 15L
        const val READ_TIMEOUT_SECONDS = 30L

        /** The shops of blocks loaded before, in the no-backup directory (design D11 of store-detection). */
        const val SHOP_BLOCKS_FILE = "stores/shop-blocks.json"
        const val RECIPE_IMAGE_DIRECTORY = "recipe-images"
    }
}

/**
 * The error log in `noBackupFilesDir`. The crash handler creates its own with this, without the [AppContainer], which
 * may itself be what failed (design D7 of in-app-bug-reporter).
 */
fun errorLogStore(context: Context): ErrorLogStore =
    ErrorLogStore(File(context.noBackupFilesDir, ErrorLogStore.FILE_NAME))

/** Records [throwable], caught where an update gives up, in the error log (task 4.3 of in-app-bug-reporter). */
fun recordUpdateError(context: Context, throwable: Throwable) {
    errorLogStore(context).caught(throwable, Area.UPDATES)
}
