package io.github.tycho991.kombu.data.tasks

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_1_2
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_2_3
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_3_4
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Task 2.1 of task-sync: the task tables, and the migration that adds them without touching recipes. */
@RunWith(RobolectricTestRunner::class)
class TaskDatabaseTest {
    private val database = inMemoryDatabase()
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()

    @get:Rule
    val migrations =
        MigrationTestHelper(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
            KombuDatabase::class.java,
        )

    @After
    fun close() {
        database.close()
    }

    @Test
    fun storesListsAndTasksInEveryStateUnchanged() = runTest {
        val listId = lists.insert(taskList().toEntity())
        val gone = taskList("gone").copy(name = null, color = null, ctag = "c", state = TaskListState.GONE)
        val goneId = lists.insert(gone.toEntity())
        assertEquals(gone.copy(localId = goneId), lists.byLocalId(goneId)?.toModel())

        everyState(listId).forEach { task ->
            val localId = tasks.insert(task.toEntity())

            assertEquals(task.copy(localId = localId), tasks.byLocalId(localId)?.toModel())
        }
    }

    @Test
    fun extractsTheShownVersionForLists() = runTest {
        val listId = lists.insert(taskList().toEntity())
        val done = synced(listId, "a", "Milch").let {
            it.copy(local = completed(checkNotNull(it.base)), state = TaskState.CHANGED)
        }
        val garbage = synced(listId, "b", "x").copy(base = "kein iCalendar")

        val entity = checkNotNull(tasks.byLocalId(tasks.insert(done.toEntity())))
        val unreadable = checkNotNull(tasks.byLocalId(tasks.insert(garbage.toEntity())))

        assertEquals("Milch", entity.summary)
        assertEquals("Kühlregal", entity.categories)
        assertTrue(entity.completed)
        assertTrue(entity.readable)
        assertFalse(unreadable.readable)
        assertEquals("", unreadable.summary)
    }

    @Test
    fun migrationThreeAddsTheTaskTablesAndKeepsRecipes() {
        val name = "migration-3-test.db"
        migrations.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO recipes (localId, remoteId, baseJson, localJson, state, name, keywords, imageState) " +
                    "VALUES (1, '10', '{}', '{\"name\":\"Suppe\"}', 'CHANGED', 'Suppe', '', 'NONE')",
            )
            db.execSQL("INSERT INTO sync_status (id, credentialsRejected, localChangeSeq) VALUES (0, 0, 4)")
        }

        val migrated = migrations.runMigrationsAndValidate(name, 3, true, MIGRATION_2_3)
        val recipe = migrated.query("SELECT state, localJson FROM recipes WHERE localId = 1").use { rows ->
            rows.moveToNext()
            rows.getString(0) to rows.getString(1)
        }
        val seq = migrated.query("SELECT localChangeSeq FROM sync_status").use {
            it.moveToNext()
            it.getLong(0)
        }
        val taskCount = migrated.query("SELECT COUNT(*) FROM tasks").use {
            it.moveToNext()
            it.getInt(0)
        }
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals("CHANGED" to "{\"name\":\"Suppe\"}", recipe)
        assertEquals(4L, seq)
        assertEquals(0, taskCount)
    }

    @Test
    fun migrationFourFillsTheQuantityFromTheShownVersion() {
        val name = "migration-4-test.db"
        val withQuantity = VTodo.new("m", "Mehl", taskClock).apply { quantity = "500 g" }.toIcs()
        val changedQuantity = VTodo.new("b", "Butter", taskClock).apply { quantity = "1 package" }.toIcs()
        val without = ics("e", "Eier")
        migrations.createDatabase(name, 3).use { db ->
            db.execSQL("INSERT INTO task_lists (localId, href, writable, state) VALUES (1, '$LIST_HREF', 1, 'ACTIVE')")
            insertTask(db, 1, withQuantity, null, "SYNCED")
            insertTask(db, 2, without, changedQuantity, "CHANGED")
            insertTask(db, 3, without, null, "SYNCED")
            insertTask(db, 4, "kein iCalendar", null, "SYNCED")
        }

        val migrated = migrations.runMigrationsAndValidate(name, 4, true, MIGRATION_3_4)
        val quantities = migrated.query("SELECT localId, quantity, localIcs FROM tasks ORDER BY localId").use { rows ->
            buildList {
                while (rows.moveToNext()) add(Triple(rows.getLong(0), rows.getString(1), rows.isNull(2)))
            }
        }
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(
            listOf(
                Triple(1L, "500 g", true),
                Triple(2L, "1 package", false),
                Triple(3L, null, true),
                Triple(4L, null, true),
            ),
            quantities,
        )
    }

    private fun insertTask(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        id: Long,
        base: String,
        local: String?,
        state: String,
    ) {
        db.execSQL(
            "INSERT INTO tasks (localId, listId, href, baseIcs, localIcs, state, summary, categories, completed, " +
                "readable) VALUES (?, 1, ?, ?, ?, ?, '', '', 0, 1)",
            arrayOf<Any?>(id, "$LIST_HREF$id.ics", base, local, state),
        )
    }

    @Test
    fun everyVersionMigratesToTheExportedSchema() {
        val name = "schema-4-test.db"
        migrations.createDatabase(name, 1).close()

        migrations.runMigrationsAndValidate(name, 4, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)
    }
}
