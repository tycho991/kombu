package io.github.tycho991.kombu.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.RoomMealStore
import io.github.tycho991.kombu.data.recipes.BrowsePreferences
import io.github.tycho991.kombu.data.recipes.ImageStore
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.RoomRecipeStore
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.sharing.SharingRepository
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreRepository
import io.github.tycho991.kombu.data.tasks.HouseholdPreferences
import io.github.tycho991.kombu.data.tasks.RoomTaskStore
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.StoreLinkRepository
import io.github.tycho991.kombu.data.tasks.StorePreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.report.Reporting
import io.github.tycho991.kombu.stores.FakeShopBlockStore
import io.github.tycho991.kombu.stores.StoreDetection
import io.github.tycho991.kombu.stores.StoreDetector
import io.github.tycho991.kombu.timers.Boot
import io.github.tycho991.kombu.timers.CookingTimers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The app's data layer for UI tests: an in-memory recipe database, a temporary image directory and DataStore,
 * a [FakeSyncControl], and the [dependencies] to pass to the screens. Call [close] after the test.
 */
class TestApp(
    val accounts: FakeAccountService = FakeAccountService(signedIn = testCredentials),
    status: Flow<SyncStatus>? = null,
    reporting: Reporting? = null,
    withStores: Boolean = false,
) : AutoCloseable {
    private val directory: File = Files.createTempDirectory("kombu-test").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: KombuDatabase =
        KombuDatabase.inMemory(RuntimeEnvironment.getApplication())
    val images = ImageStore(File(directory, "images"))
    val recipes = RecipeRepository(database, images)
    val store = RoomRecipeStore(database, images)
    val browse = BrowsePreferences(
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "browse.preferences_pb") }),
    )
    val sync = FakeSyncControl()
    val timerSystem = FakeTimerSystem()
    var now = 1_000_000L
    val timers = CookingTimers(
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "timers.preferences_pb") }),
        timerSystem,
        boot = { Boot(count = 1, bootedAt = 0, uptime = 0) },
        clock = { now },
    )
    val lists = FakeTaskListsApi()

    /** The time of task edits follows [now], so tests can move it. */
    private val taskClock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = Instant.ofEpochMilli(now)
    }
    val tasks = TaskRepository(database, taskClock)
    val taskLists = TaskListRepository(database, lists)
    val taskStore = RoomTaskStore(database)
    val shopping = ShoppingPreferences(
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "shopping.preferences_pb") }),
    )
    val calendars = FakePlanCalendarsApi()

    /** The device's time zone for the plan; tests of days and slots set it. */
    var zone: ZoneId = ZoneOffset.UTC
    val meals = MealRepository(
        database,
        { RuntimeEnvironment.getApplication().resources.getQuantityString(R.plurals.meal_servings_event, it, it) },
        { testCredentials.server.url },
        taskClock,
        { zone },
    )
    val planCalendars = PlanCalendarRepository(database, calendars)
    private var choreUids = 0
    val chores = ChoreRepository(database, taskClock, { zone }) { "chore-${++choreUids}" }
    val choreLists = ChoreListRepository(database, lists)
    val mealStore = RoomMealStore(database) { zone }
    val links = FakeLinkImports()

    /** The NFC of the pretend phone: on, with no tag held to it. */
    val tagWriter = FakeTagWriter()

    /** Sharing on the pretend server; a share marks the list or calendar as shared in the pretend listings. */
    val sharingApi = FakeSharingApi { href ->
        lists.remote.replaceAll { if (it.href.toString() == href) it.copy(sharedByMe = true) else it }
        calendars.remote.replaceAll { if (it.href.toString() == href) it.copy(sharedByMe = true) else it }
    }
    val sharing = SharingRepository(database, sharingApi, recipes)

    /** What the household area remembers, such as the dismissed swipe hint. */
    val householdStore = PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { File(directory, "household.preferences_pb") },
    )
    val household = HouseholdPreferences(householdStore)

    /** The pretend phone's position, for store detection. */
    val location = FakeLocationSource()

    /** The pretend Overpass server. */
    val shops = FakeShopSource()

    /** The shops kept on the pretend phone. */
    val shopBlocks = FakeShopBlockStore()
    val storePreferences = StorePreferences(
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "stores.preferences_pb") }),
    )
    val storeLinks = StoreLinkRepository(database, tasks, taskClock)
    val stores = StoreDetection(
        detector = StoreDetector(storePreferences.settings, storeLinks.linkedStores(), location, shops, shopBlocks) {
            now
        },
        preferences = storePreferences,
        links = storeLinks,
        location = location,
    )
    val dependencies = KombuDependencies(
        accounts = accounts,
        recipes = recipes,
        browse = browse,
        sync = sync,
        timers = timers,
        tasks = tasks,
        taskLists = taskLists,
        shopping = shopping,
        meals = meals,
        planCalendars = planCalendars,
        chores = chores,
        choreLists = choreLists,
        sharing = sharing,
        status = status ?: recipes.status(),
        clock = { now },
        zone = { zone },
        links = links,
        reporting = reporting,
        tagWriter = tagWriter,
        household = household,
        stores = stores.takeIf { withStores },
    )

    /** Stores a synced recipe from [json] and returns it with its local id. */
    fun insert(json: String, state: RecipeState = RecipeState.SYNCED, remoteId: String? = "r${json.hashCode()}") =
        runBlocking {
            val recipe = RemoteRecipe(Json.parseToJsonElement(json) as JsonObject)
            store.insert(
                if (state == RecipeState.CREATED) {
                    LocalRecipe(local = recipe, state = state)
                } else {
                    LocalRecipe(remoteId = remoteId, base = recipe, state = state)
                },
            )
        }

    override fun close() {
        database.close()
        scope.cancel()
        directory.deleteRecursively()
    }
}

/**
 * Creates [TestApp]s and closes them after the test. Order it outside the compose rule, so the database is closed
 * only after the composition that reads it is gone.
 */
class TestAppRule : org.junit.rules.ExternalResource() {
    private val created = mutableListOf<TestApp>()

    /** A new [TestApp], closed after the test. */
    fun create(
        accounts: FakeAccountService = FakeAccountService(signedIn = testCredentials),
        status: Flow<SyncStatus>? = null,
        reporting: Reporting? = null,
        withStores: Boolean = false,
    ): TestApp = TestApp(accounts, status, reporting, withStores).also { created += it }

    override fun after() {
        created.forEach(TestApp::close)
    }
}
