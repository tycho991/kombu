package io.github.tycho991.kombu.data.tasks

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tycho991.kombu.caldavclient.DescriptionResult
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.meals.ChooseResult
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.PlanCalendarsApi
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_8_9
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Tasks 3.1, 3.2 and 3.4 of shared-list-names: the owner and sharing of chosen lists and the plan calendar, stored on
 * the device when they are chosen or created, and the migration to version 9 (design D4).
 */
@RunWith(RobolectricTestRunner::class)
class SharedStateTest {
    private val database = inMemoryDatabase()

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KombuDatabase::class.java)

    @After
    fun close() {
        database.close()
    }

    private fun remoteList(
        name: String,
        owned: Boolean = true,
        ownerName: String? = null,
        sharedByMe: Boolean = false,
    ) = TaskList(
        href = "https://cloud.example.org/remote.php/dav/calendars/alex/${name.lowercase()}/".toHttpUrl(),
        name = name,
        color = null,
        ctag = "c1",
        syncToken = null,
        writable = true,
        owned = owned,
        ownerName = ownerName,
        sharedByMe = sharedByMe,
    )

    private val api = object : TaskListsApi {
        override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
            NextcloudResult.Failure(NextcloudError.Unreachable)

        override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
            NextcloudResult.Success(remoteList(name, sharedByMe = false))
    }

    private val lists = TaskListRepository(database, api)

    @Test
    fun choosingASharedListStoresItsOwner() = runTest {
        lists.choose(remoteList("Einkauf", owned = false, ownerName = "Sam"))
        lists.choose(remoteList("Haushalt", sharedByMe = true))

        val stored = lists.lists().first().associateBy { it.name }

        assertFalse(stored.getValue("Einkauf").owned)
        assertEquals("Sam", stored.getValue("Einkauf").ownerName)
        assertFalse(stored.getValue("Einkauf").sharedByMe)
        assertTrue(stored.getValue("Haushalt").owned)
        assertTrue(stored.getValue("Haushalt").sharedByMe)
    }

    @Test
    fun choosingASharedChoreListStoresItsOwner() = runTest {
        val chores = ChoreListRepository(database, api)
        val chosen = chores.choose(remoteList("Haushalt", owned = false, ownerName = "Sam")) as ChoreListResult.Chosen

        assertFalse(chosen.list.owned)
        assertEquals("Sam", chores.list().first()?.ownerName)
    }

    @Test
    fun aCreatedListIsOwnedAndNotShared() = runTest {
        val created = (lists.createList("Drogerie") as NextcloudResult.Success).value

        assertTrue(created.owned)
        assertFalse(created.sharedByMe)
    }

    @Test
    fun choosingASharedPlanCalendarStoresItsOwnerAndSharing() = runTest {
        val api = object : PlanCalendarsApi {
            override suspend fun calendars(): NextcloudResult<List<EventCalendar>> =
                NextcloudResult.Failure(NextcloudError.Unreachable)

            override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> =
                NextcloudResult.Failure(NextcloudError.Unreachable)

            override suspend fun setDescription(calendar: EventCalendar, text: String) =
                NextcloudResult.Success(DescriptionResult.Written)
        }
        val plans = PlanCalendarRepository(database, api)
        val calendar = EventCalendar(
            href = "https://cloud.example.org/remote.php/dav/calendars/alex/plan_shared_by_sam/".toHttpUrl(),
            name = "Essensplan",
            color = null,
            description = null,
            ctag = "c1",
            writable = true,
            owned = false,
            ownerName = "Sam",
        )

        val chosen = (plans.choose(calendar) as ChooseResult.Chosen).calendar

        assertEquals("Sam", chosen.ownerName)
        assertEquals("Sam", plans.calendar().first()?.ownerName)
        assertFalse(checkNotNull(plans.calendar().first()).sharedByMe)
    }

    @Test
    fun migrationNineAddsTheSharedStateAndKeepsTheMarkOfSharedAddresses() {
        val name = "migration-9-test.db"
        migrations.createDatabase(name, 8).use { db ->
            fun list(localId: Int, href: String) = db.execSQL(
                "INSERT INTO task_lists (localId, href, name, writable, state, purpose) " +
                    "VALUES (?, ?, 'x', 1, 'ACTIVE', 'SHOPPING')",
                arrayOf<Any?>(localId, href),
            )
            list(1, "https://x/calendars/alex/einkauf/")
            list(2, "https://x/calendars/alex/einkauf_shared_by_sam/")
            list(3, "https://x/calendars/alex/sharedxbyxfoo/")
            db.execSQL(
                "INSERT INTO plan_calendar (localId, href, writable, owned, state, breakfast, lunch, dinner) " +
                    "VALUES (1, 'https://x/calendars/alex/plan/', 1, 1, 'ACTIVE', 480, 750, 1110)",
            )
        }

        val migrated = migrations.runMigrationsAndValidate(name, 9, true, MIGRATION_8_9)
        fun strings(sql: String): List<String> = migrated.query(sql).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        val lists = strings(
            "SELECT localId || '|' || owned || '|' || IFNULL(ownerName, '-') || '|' || sharedByMe " +
                "FROM task_lists ORDER BY localId",
        )
        val plan = strings("SELECT IFNULL(ownerName, '-') || '|' || sharedByMe FROM plan_calendar")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(listOf("1|1|-|0", "2|0|-|0", "3|1|-|0"), lists)
        assertEquals(listOf("-|0"), plan)
    }
}
