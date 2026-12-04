package io.github.tycho991.kombu.data.meals

import androidx.room.testing.MigrationTestHelper
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.meals.db.toModel
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_4_5
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant
import java.time.LocalTime

/** Task 2.1 of meal-plan: the meal tables, and the migration that adds them without touching recipes and tasks. */
@RunWith(RobolectricTestRunner::class)
class MealDatabaseTest {
    private val database = inMemoryDatabase()
    private val calendars = database.planCalendarDao()
    private val meals = database.mealDao()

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
    fun storesTheCalendarAndMealsInEveryStateUnchanged() = runTest {
        val calendar = planCalendar().copy(
            description = "Plan",
            ctag = "c",
            state = PlanState.GONE,
            syncedFrom = 5,
            slots = SlotTimes(LocalTime.of(7, 15), LocalTime.of(12, 0), LocalTime.of(19, 45)),
        )
        val calendarId = calendars.insert(calendar.toEntity())
        assertEquals(calendar.copy(localId = calendarId), calendars.get()?.toModel())

        val synced = syncedMeal(calendarId, "s", "Linsensuppe", "2026-12-04T18:30")
        listOf(
            synced,
            LocalMeal(
                calendarId = calendarId,
                href = "${PLAN_HREF}c.ics",
                local = mealIcs("c", "Reste", "2026-12-05T12:30"),
                state = TaskState.CREATED,
                localChangeAt = 3,
                pendingRecipeLocalId = 7,
            ),
            syncedMeal(calendarId, "d", "Pizza", "2026-12-06T18:30").copy(state = TaskState.DELETED, localChangeAt = 5),
            syncedMeal(calendarId, "k", "Dal", "2026-12-07T18:30").let {
                it.copy(
                    local = mealIcs("k", "Curry", "2026-12-07T18:30"),
                    server = mealIcs("k", "Chili", "2026-12-07T18:30"),
                    serverEtag = "\"k-2\"",
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    uploadError = TaskUploadError.READ_ONLY,
                )
            },
        ).forEach { meal ->
            val localId = meals.insert(meal.toEntity(berlin))
            assertEquals(meal.copy(localId = localId), meals.byLocalId(localId)?.toModel())
        }
    }

    @Test
    fun extractsTheShownVersion() = runTest {
        val calendarId = calendars.insert(planCalendar().toEntity())
        val meal = syncedMeal(calendarId, "a", "Linsensuppe", "2026-12-04T18:30").copy(
            local = mealIcs("a", "Linsensuppe", "2026-12-04T19:00") {
                setRecipe("12", server)
                setServings(4, "4 servings")
            },
            state = TaskState.CHANGED,
        )
        val allDay = syncedMeal(calendarId, "g", "x", "2026-12-05T12:00").copy(
            base = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:g\r\n" +
                "DTSTART;VALUE=DATE:20261205\r\nDTEND;VALUE=DATE:20261207\r\nSUMMARY:Grillfest\r\n" +
                "RRULE:FREQ=YEARLY\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n",
        )
        val garbage = syncedMeal(calendarId, "b", "x", "2026-12-05T12:00").copy(base = "kein iCalendar")

        val row = checkNotNull(meals.byLocalId(meals.insert(meal.toEntity(berlin))))
        val day = checkNotNull(meals.byLocalId(meals.insert(allDay.toEntity(berlin))))
        val unreadable = checkNotNull(meals.byLocalId(meals.insert(garbage.toEntity(berlin))))

        assertEquals("Linsensuppe", row.title)
        assertEquals(at("2026-12-04T19:00").toInstant().toEpochMilli(), row.startAt)
        assertEquals(at("2026-12-04T19:30").toInstant().toEpochMilli(), row.endAt)
        assertEquals("12", row.recipeId)
        assertEquals(4, row.servings)
        assertEquals("a", row.uid)
        assertTrue(row.url.orEmpty().endsWith("/recipe/12"))
        assertFalse(row.allDay || row.recurring)
        assertTrue(day.allDay && day.recurring)
        assertEquals(Instant.parse("2026-12-05T00:00:00Z").toEpochMilli(), day.startAt)
        assertEquals(Instant.parse("2026-12-07T00:00:00Z").toEpochMilli(), day.endAt)
        assertFalse(unreadable.readable)
        assertNull(unreadable.startAt)
        assertEquals("", unreadable.title)
    }

    @Test
    fun migrationFiveAddsTheMealTablesAndKeepsRecipesAndTasks() {
        val name = "migration-5-test.db"
        migrations.createDatabase(name, 4).use { db ->
            db.execSQL(
                "INSERT INTO recipes (localId, remoteId, baseJson, localJson, state, name, keywords, imageState) " +
                    "VALUES (1, '10', '{}', '{\"name\":\"Suppe\"}', 'CHANGED', 'Suppe', '', 'NONE')",
            )
            db.execSQL(
                "INSERT INTO task_lists (localId, href, writable, state) VALUES (1, 'https://x/l/', 1, 'ACTIVE')",
            )
            db.execSQL(
                "INSERT INTO tasks (localId, listId, href, baseIcs, localIcs, state, summary, categories, completed, " +
                    "readable) VALUES (1, 1, 'https://x/l/a.ics', 'b', 'l', 'CHANGED', 'Milch', '', 0, 1)",
            )
        }

        val migrated = migrations.runMigrationsAndValidate(name, 5, true, MIGRATION_4_5)
        fun count(sql: String): Int = migrated.query(sql).use {
            it.moveToNext()
            it.getInt(0)
        }
        val recipes = count("SELECT COUNT(*) FROM recipes WHERE state = 'CHANGED'")
        val tasks = count("SELECT COUNT(*) FROM tasks WHERE state = 'CHANGED' AND localIcs = 'l'")
        val mealRows = count("SELECT COUNT(*) FROM meals") + count("SELECT COUNT(*) FROM plan_calendar")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(1, recipes)
        assertEquals(1, tasks)
        assertEquals(0, mealRows)
    }
}
