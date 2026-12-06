package io.github.tycho991.kombu.data.tasks

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_6_7
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.db.PurchaseTriggers
import io.github.tycho991.kombu.data.tasks.db.toEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import java.time.ZoneId

/**
 * Task 4.1 of household-chores: the purpose of a list, the chore columns of a task row, the purchase triggers that
 * ignore chore lists, and the migration to version 7 (design D1, D2 and D10).
 */
@RunWith(RobolectricTestRunner::class)
class ChoreDatabaseTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)

    @get:Rule
    val migrations = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        KombuDatabase::class.java,
    )

    @After
    fun close() {
        database.close()
    }

    private suspend fun list(name: String, purpose: TaskListPurpose): Long =
        database.taskListDao().insert(taskList(name).copy(purpose = purpose).toEntity())

    private suspend fun row(task: LocalTask) =
        checkNotNull(database.taskDao().byLocalId(checkNotNull(store.insert(task)).localId))

    private fun completedTask(listId: Long, uid: String, summary: String): LocalTask =
        synced(listId, uid, summary).let { it.copy(base = completed(checkNotNull(it.base))) }

    @Test
    fun ticksInAChoreListAreNoPurchases() = runTest {
        val shopping = list("einkauf", TaskListPurpose.SHOPPING)
        val chores = list("haushalt", TaskListPurpose.CHORES)

        store.insert(completedTask(chores, "done-1", "Clean the sink"))
        store.insert(completedTask(shopping, "milk", "Milch"))

        assertEquals(listOf("Milch"), database.purchaseDao().all().map { it.name })
    }

    @Test
    fun aChoreRowCarriesItsChoreColumns() = runTest {
        val chores = list("haushalt", TaskListPurpose.CHORES)
        val chore = VTodo.new("chore-1", "Clean the sink", taskClock).apply {
            categories = listOf("Kitchen")
            interval = "P1W"
            effort = "1"
            setDueDate(LocalDate.of(2026, 12, 7), ZoneId.systemDefault())
        }
        val row = row(
            LocalTask(listId = chores, href = "h/chore-1.ics", base = chore.toIcs(), state = TaskState.SYNCED),
        )

        assertEquals(TaskKind.CHORE, row.kind)
        assertEquals(LocalDate.of(2026, 12, 7).toEpochDay(), row.dueDay)
        assertEquals("P1W", row.choreInterval)
        assertEquals("1", row.effort)
        assertFalse(row.dueFromTick)
    }

    @Test
    fun aCompletionRowCarriesItsChoreAndPerson() = runTest {
        val chores = list("haushalt", TaskListPurpose.CHORES)
        val entry = VTodo.new("done-1", "Clean the sink", taskClock).apply {
            complete()
            addRelation("parent-x", RelationType.PARENT)
            addRelation("chore-1", RelationType.SIBLING)
            isCompletionEntry = true
            donePerson = DonePerson("alex", "Alex")
        }
        val task = LocalTask(listId = chores, href = "h/done-1.ics", local = entry.toIcs(), state = TaskState.CREATED)
        val row = row(task.copy(dueFromTick = true))

        assertEquals(TaskKind.DONE, row.kind)
        assertEquals("chore-1", row.relatedUid)
        assertEquals("alex", row.doneBy)
        assertEquals("Alex", row.doneByName)
        assertEquals(true, row.dueFromTick)
        assertEquals(true, store.tasks(chores).single().dueFromTick)
    }

    @Test
    fun otherTasksAreOneOff() = runTest {
        val shopping = list("einkauf", TaskListPurpose.SHOPPING)
        val unreadableInterval = VTodo.new("x", "Lamp", taskClock).apply { interval = "every week" }
        val plain = row(synced(shopping, "milk", "Milch"))
        val odd = row(
            LocalTask(listId = shopping, href = "h/x.ics", base = unreadableInterval.toIcs(), state = TaskState.SYNCED),
        )

        assertEquals(TaskKind.ONE_OFF, plain.kind)
        assertEquals(TaskKind.ONE_OFF, odd.kind)
        assertNull(plain.dueDay)
    }

    @Test
    fun migrationSevenKeepsEverythingAndMakesTheListsShoppingLists() {
        val name = "migration-7-test.db"
        migrations.createDatabase(name, 6).use { db ->
            db.execSQL(
                "INSERT INTO task_lists (localId, href, writable, state) VALUES (1, 'https://x/l/', 1, 'ACTIVE')",
            )
            db.execSQL(
                "INSERT INTO tasks (localId, listId, href, baseIcs, localIcs, state, summary, categories, " +
                    "completed, completedAt, readable, quantity) " +
                    "VALUES (1, 1, 'https://x/l/1.ics', 'b', 'l', 'CHANGED', 'Milch', '', 0, NULL, 1, '2')",
            )
            db.execSQL("INSERT INTO purchase (listId, name, boughtAt) VALUES (1, 'Brot', 1000)")
        }

        val migrated = migrations.runMigrationsAndValidate(name, 7, true, MIGRATION_6_7)
        fun strings(sql: String): List<String> = migrated.query(sql).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        val purposes = strings("SELECT purpose FROM task_lists")
        val tasks = strings("SELECT summary || '|' || state || '|' || quantity || '|' || dueFromTick FROM tasks")
        val kinds = strings("SELECT COUNT(*) FROM tasks WHERE kind IS NULL AND dueDay IS NULL")
        val purchases = strings("SELECT name FROM purchase")
        val triggers = strings("SELECT name FROM sqlite_master WHERE type = 'trigger' ORDER BY name")
        migrated.execSQL(
            "INSERT INTO task_lists (localId, href, writable, state, purpose) " +
                "VALUES (2, 'https://x/h/', 1, 'ACTIVE', 'CHORES')",
        )
        migrated.execSQL(
            "INSERT INTO tasks (localId, listId, href, state, summary, categories, completed, completedAt, " +
                "readable) VALUES (2, 2, 'https://x/h/2.ics', 'SYNCED', 'Clean the sink', '', 1, 2000, 1)",
        )
        val afterChore = strings("SELECT name FROM purchase")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(listOf("SHOPPING"), purposes)
        assertEquals(listOf("Milch|CHANGED|2|0"), tasks)
        assertEquals(listOf("1"), kinds)
        assertEquals(listOf("Brot"), purchases)
        assertEquals(PurchaseTriggers.names.sorted(), triggers)
        assertEquals(listOf("Brot"), afterChore)
    }
}
