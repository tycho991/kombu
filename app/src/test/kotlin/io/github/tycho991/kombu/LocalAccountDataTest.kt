package io.github.tycho991.kombu

import androidx.room.Room
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.recipes.ImageStore
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.RoomRecipeStore
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.RECIPE_DATABASE_NAME
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskListsApi
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.SyncRunner
import io.github.tycho991.kombu.ui.FakePlanCalendarsApi
import io.github.tycho991.kombu.ui.FakeSyncControl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.nio.file.Files
import java.time.LocalDate

/**
 * Task 4.1 of task-sync and task 5.4 of meal-plan: logout counts and deletes recipes, tasks and meals together
 * (design D11 of task-sync, design D9 of meal-plan).
 */
@RunWith(RobolectricTestRunner::class)
class LocalAccountDataTest {
    private val database =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), KombuDatabase::class.java).build()
    private val recipes = RecipeRepository(database, ImageStore(Files.createTempDirectory("kombu-images").toFile()))
    private val tasks = TaskRepository(database)
    private val lists = TaskListRepository(
        database,
        object : TaskListsApi {
            override suspend fun taskLists(): NextcloudResult<List<TaskList>> = NextcloudResult.Success(emptyList())

            override suspend fun createTaskList(name: String): NextcloudResult<TaskList> = error("not used")
        },
    )
    private val sync = FakeSyncControl()
    private val order = mutableListOf<String>()
    private val runner = SyncRunner(
        {
            order += "recipes synced"
            SyncResult.Success
        },
        { SyncResult.Success },
        { SyncResult.Success },
    )
    private val calendars = FakePlanCalendarsApi()
    private val planCalendars = PlanCalendarRepository(database, calendars)
    private val meals = MealRepository(database, { "$it servings" }, { null })
    private val data = LocalAccountData(recipes, tasks, planCalendars, sync, runner)

    @After
    fun close() {
        database.close()
    }

    private suspend fun pending() {
        val soup = RemoteRecipe(buildJsonObject { put("name", "Suppe") })
        RoomRecipeStore(database, ImageStore(Files.createTempDirectory("kombu").toFile()))
            .insert(LocalRecipe(local = soup, state = RecipeState.CREATED))
        val list = lists.choose(
            TaskList(
                "https://cloud.example.org/remote.php/dav/calendars/alex/einkauf/".toHttpUrl(),
                "Einkauf",
                null,
                null,
                null,
                true,
            ),
        )
        tasks.create(list.localId, "Milch")
        tasks.create(list.localId, "Brot")
    }

    @Test
    fun theConfirmationCountsPendingRecipesAndTasks() = runTest {
        pending()

        assertEquals(3, data.unsyncedCount())
    }

    @Test
    fun theConfirmationCountsPendingMealChangesWithTheTaskChanges() = runTest {
        val list = lists.choose(
            TaskList(
                "https://cloud.example.org/remote.php/dav/calendars/alex/einkauf/".toHttpUrl(),
                "Einkauf",
                null,
                null,
                null,
                true,
            ),
        )
        tasks.create(list.localId, "Milch")
        plannedMeals()

        assertEquals(3, data.unsyncedCount())
    }

    @Test
    fun logoutDeletesRecipesTaskListsMealsAndThePlanCalendarWhileNoSyncRuns() = runTest {
        pending()
        plannedMeals()

        data.clearAll()
        runner.run()

        assertEquals(0, data.unsyncedCount())
        assertTrue(lists.lists().first().isEmpty())
        assertTrue(recipes.recipes().first().isEmpty())
        assertNull(planCalendars.calendar().first())
        assertTrue(meals.mealsFrom(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).isEmpty())
        assertTrue("cancelAll" in sync.calls)
        assertEquals(listOf("recipes synced"), order)
    }

    /** Two meals planned on the device and not uploaded yet. */
    private suspend fun plannedMeals() {
        planCalendars.choose(calendars.add("essensplan", "Essensplan"))
        meals.add(LocalDate.of(2026, 12, 4), MealSlot.DINNER, "Linsensuppe")
        meals.add(LocalDate.of(2026, 12, 5), MealSlot.LUNCH, "Reste")
    }

    @Test
    fun theTaskTablesLiveInTheDatabaseTheBackupRulesExclude() {
        val file = KombuDatabase.open(RuntimeEnvironment.getApplication())
        val tables = file.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'")
            .use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }
        val name = file.openHelper.databaseName
        file.close()

        assertEquals(RECIPE_DATABASE_NAME, name)
        assertTrue(tables.containsAll(listOf("task_lists", "tasks", "task_sync_status")))
        assertTrue(tables.containsAll(listOf("plan_calendar", "meals", "meal_sync_status")))
    }
}
