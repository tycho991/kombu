package io.github.tycho991.kombu.data.tasks

import androidx.room.testing.MigrationTestHelper
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.ImageStore
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_10_11
import io.github.tycho991.kombu.data.recipes.db.MIGRATION_5_6
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.recipes.recipe
import io.github.tycho991.kombu.data.tasks.db.HistoryCallback
import io.github.tycho991.kombu.data.tasks.db.PurchaseTriggers
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Tasks 2.1 and 2.2 of thumb-reach-layout: the purchase history the triggers on `tasks` keep (spec "Purchase
 * history" of shopping-list), and the migration that adds it.
 */
@RunWith(RobolectricTestRunner::class)
class PurchaseHistoryTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private val clock = MovableClock(taskClock.instant())
    private var uids = 0
    private val repository = TaskRepository(database, clock) { "kombu-${++uids}" }
    private val lists = TaskListRepository(
        database,
        object : TaskListsApi {
            override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
                NextcloudResult.Failure(NextcloudError.Unreachable)

            override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
                NextcloudResult.Failure(NextcloudError.Unreachable)
        },
    )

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

    private suspend fun list(path: String = "einkauf"): Long = lists.choose(
        TaskList(
            "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
            path,
            null,
            "ctag",
            null,
            true,
        ),
    ).localId

    private suspend fun history(listId: Long): List<Purchase> = repository.purchases(listId).first()

    /** Adds [summary] here and ticks it off at the clock's time; returns its local id. */
    private suspend fun tickOff(listId: Long, summary: String): Long {
        val localId = (repository.create(listId, summary) as EditResult.Done).localId
        repository.change(localId, TaskEdit.Complete)
        return localId
    }

    /** A task another member ticked off at [at], as a sync downloads it. */
    private fun downloaded(listId: Long, uid: String, summary: String, at: Instant): LocalTask =
        synced(listId, uid, summary).copy(base = doneIcs(uid, summary, at))

    private fun doneIcs(uid: String, summary: String, at: Instant): String =
        checkNotNull(VTodo.parse(ics(uid, summary), taskClock)).apply { complete(at) }.toIcs()

    private fun millis(at: Instant): Long = at.epochSecond * 1000

    @Test
    fun ownAndHouseholdTickOffs() = runTest {
        val listId = list()
        tickOff(listId, "Milch")
        val brot = checkNotNull(store.insert(synced(listId, "b", "Brot")))
        val yesterday = clock.instant().minus(Duration.ofDays(1))
        store.replace(brot, brot.copy(base = doneIcs("b", "Brot", yesterday), baseEtag = "\"b-2\""))
        store.insert(downloaded(listId, "e", "Eier", yesterday))

        assertEquals(
            setOf(
                Purchase("Brot", millis(yesterday)),
                Purchase("Eier", millis(yesterday)),
                Purchase("Milch", millis(clock.instant())),
            ),
            history(listId).toSet(),
        )
    }

    @Test
    fun countedOnce() = runTest {
        val listId = list()
        val milch = checkNotNull(repository.task(tickOff(listId, "Milch")))
        // The push settles the tick-off, then the next pull brings the server's copy of it.
        val settled = milch.copy(base = milch.local, baseEtag = "\"m-1\"", local = null, state = TaskState.SYNCED)
        store.replace(milch, settled)
        val echo = checkNotNull(VTodo.parse(checkNotNull(milch.local), taskClock)).toIcs()
        store.replace(settled, settled.copy(base = echo, baseEtag = "\"m-2\""))

        assertEquals(listOf(Purchase("Milch", millis(clock.instant()))), history(listId))
    }

    @Test
    fun boughtAgain() = runTest {
        val listId = list()
        val localId = tickOff(listId, "Milch")
        val lastWeek = clock.instant()
        repository.change(localId, TaskEdit.Reuse(quantity = null, category = null))
        assertEquals(1, history(listId).size)

        clock.now = lastWeek.plus(Duration.ofDays(7))
        repository.change(localId, TaskEdit.Complete)

        assertEquals(
            listOf(Purchase("Milch", millis(lastWeek)), Purchase("Milch", millis(clock.instant()))),
            history(listId),
        )
    }

    @Test
    fun reopenedAndTickedOffInTheSameSecondCountsOnce() = runTest {
        val listId = list()
        val localId = tickOff(listId, "Milch")
        repository.change(localId, TaskEdit.Reopen)

        assertEquals(EditResult.Done(localId), repository.change(localId, TaskEdit.Complete))
        assertEquals(1, history(listId).size)
    }

    @Test
    fun openAndUnreadableTasksAddNothing() = runTest {
        val listId = list()
        store.insert(synced(listId, "o", "Öl"))
        store.insert(synced(listId, "x", "x").copy(base = "kein iCalendar"))

        assertEquals(emptyList<Purchase>(), history(listId))
    }

    @Test
    fun forgetsEntriesOlderThanAYearWhenTheDatabaseOpens() = runTest {
        val listId = list()
        val other = list("baumarkt")
        val old = clock.instant().minus(Duration.ofDays(400))
        val recent = clock.instant().minus(Duration.ofDays(300))
        store.insert(downloaded(listId, "a", "Mehl", old))
        store.insert(downloaded(listId, "b", "Zucker", recent))
        store.insert(downloaded(other, "c", "Schrauben", old))
        val recipes = RecipeRepository(database, ImageStore(Files.createTempDirectory("kombu-images").toFile()))
        val soup = recipes.create(recipe("Linsensuppe"))
        recipes.recordCooking(soup, millis(old))
        assertEquals(2, history(listId).size)

        HistoryCallback { millis(clock.instant()) }.onOpen(database.openHelper.writableDatabase)

        assertEquals(listOf("Zucker"), history(listId).map { it.name })
        assertEquals(emptyList<Purchase>(), history(other))
        assertEquals(emptyMap<Long, List<Long>>(), recipes.cookingStarts().first())
    }

    @Test
    fun aDateAheadFromAnotherClientErasesNothing() = runTest {
        val listId = list()
        store.insert(downloaded(listId, "a", "Mehl", clock.instant().minus(Duration.ofDays(30))))

        store.insert(downloaded(listId, "b", "Zucker", Instant.parse("2099-01-01T00:00:00Z")))
        HistoryCallback { millis(clock.instant()) }.onOpen(database.openHelper.writableDatabase)

        assertEquals(listOf("Mehl", "Zucker"), history(listId).map { it.name })
    }

    @Test
    fun stoppingToUseAListAndLogoutDeleteTheHistory() = runTest {
        val einkauf = list()
        val baumarkt = list("baumarkt")
        tickOff(einkauf, "Milch")
        tickOff(baumarkt, "Schrauben")

        lists.stopUsing(einkauf, confirmed = true)
        assertEquals(emptyList<Purchase>(), history(einkauf))
        assertEquals(1, history(baumarkt).size)

        repository.clearAll()
        assertEquals(emptyList<Any>(), database.purchaseDao().all())
    }

    @Test
    fun migrationSixSeedsThePurchasesAndKeepsEverythingElse() {
        val name = "migration-6-test.db"
        val done = millis(taskClock.instant())
        migrations.createDatabase(name, 5).use { db ->
            db.execSQL(
                "INSERT INTO recipes (localId, remoteId, baseJson, localJson, state, name, keywords, imageState) " +
                    "VALUES (1, '10', '{}', '{\"name\":\"Suppe\"}', 'CHANGED', 'Suppe', '', 'NONE')",
            )
            db.execSQL(
                "INSERT INTO task_lists (localId, href, writable, state) VALUES (1, 'https://x/l/', 1, 'ACTIVE')",
            )
            fun task(id: Int, summary: String, completed: Int, completedAt: Long?, state: String = "SYNCED") =
                db.execSQL(
                    "INSERT INTO tasks (localId, listId, href, baseIcs, localIcs, state, summary, categories, " +
                        "completed, completedAt, readable) VALUES (?, 1, ?, 'b', 'l', ?, ?, '', ?, ?, 1)",
                    arrayOf<Any?>(id, "https://x/l/$id.ics", state, summary, completed, completedAt),
                )
            task(1, "Milch", 0, null, state = "CHANGED")
            task(2, "Brot", 1, done)
            task(3, "Eier", 1, done - 1000, state = "CHANGED")
            task(4, "Salz", 1, null)
            db.execSQL(
                "INSERT INTO plan_calendar (localId, href, writable, owned, state, breakfast, lunch, dinner) " +
                    "VALUES (1, 'https://x/p/', 1, 1, 'ACTIVE', 0, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO meals (localId, calendarId, href, localIcs, state, title, allDay, recurring, readable) " +
                    "VALUES (1, 1, 'https://x/p/a.ics', 'l', 'CREATED', 'Suppe', 0, 0, 1)",
            )
        }

        val migrated = migrations.runMigrationsAndValidate(name, 6, true, MIGRATION_5_6)
        fun strings(sql: String): List<String> = migrated.query(sql).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        val purchases = strings("SELECT name || '@' || boughtAt FROM purchase ORDER BY boughtAt")
        val kept = strings("SELECT name FROM recipes WHERE state = 'CHANGED'") +
            strings("SELECT summary FROM tasks WHERE state = 'CHANGED' ORDER BY localId") +
            strings("SELECT title FROM meals WHERE state = 'CREATED'") +
            strings("SELECT href FROM task_lists")
        val triggers = strings("SELECT name FROM sqlite_master WHERE type = 'trigger' ORDER BY name")
        val uses = strings("SELECT COUNT(*) FROM recipe_use")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(listOf("Eier@${done - 1000}", "Brot@$done"), purchases)
        assertEquals(listOf("Suppe", "Milch", "Eier", "Suppe", "https://x/l/"), kept)
        assertEquals(PurchaseTriggers.names.sorted(), triggers)
        assertEquals(listOf("0"), uses)
    }

    @Test
    fun aTickOffRecordsTheQuantity() = runTest {
        val listId = list()
        val milch = (repository.create(listId, "Milch", quantity = "1 l") as EditResult.Done).localId
        repository.change(milch, TaskEdit.Complete)
        tickOff(listId, "Brot")
        val yesterday = clock.instant().minus(Duration.ofDays(1))
        val mehl = checkNotNull(VTodo.parse(ics("m", "Mehl"), taskClock)).apply {
            quantity = "1 kg"
            complete(yesterday)
        }
        store.insert(synced(listId, "m", "Mehl").copy(base = mehl.toIcs()))

        assertEquals(
            setOf(
                Purchase("Milch", millis(clock.instant()), "1 l"),
                Purchase("Brot", millis(clock.instant())),
                Purchase("Mehl", millis(yesterday), "1 kg"),
            ),
            history(listId).toSet(),
        )
    }

    @Test
    fun theEchoOfATickOffKeepsTheFirstQuantity() = runTest {
        val listId = list()
        val localId = (repository.create(listId, "Milch", quantity = "1 l") as EditResult.Done).localId
        repository.change(localId, TaskEdit.Complete)
        val milch = checkNotNull(repository.task(localId))
        val settled = milch.copy(base = milch.local, baseEtag = "\"m-1\"", local = null, state = TaskState.SYNCED)
        store.replace(milch, settled)
        val echo = checkNotNull(VTodo.parse(checkNotNull(milch.local), taskClock)).apply { quantity = "2 l" }.toIcs()
        store.replace(settled, settled.copy(base = echo, baseEtag = "\"m-2\""))

        assertEquals(listOf(Purchase("Milch", millis(clock.instant()), "1 l")), history(listId))
    }

    @Test
    fun migrationElevenFillsTheQuantitiesOfDoneTasks() {
        val name = "migration-11-test.db"
        val done = millis(taskClock.instant())
        migrations.createDatabase(name, 10).use { db ->
            db.execSQL(
                "INSERT INTO task_lists (localId, href, writable, state, purpose, owned, sharedByMe) " +
                    "VALUES (1, 'https://x/l/', 1, 'ACTIVE', 'SHOPPING', 1, 0)",
            )
            fun task(id: Int, summary: String, completed: Int, completedAt: Long?, quantity: String?) = db.execSQL(
                "INSERT INTO tasks (localId, listId, href, baseIcs, state, summary, categories, completed, " +
                    "completedAt, readable, quantity, dueFromTick, choreAnytime) " +
                    "VALUES (?, 1, ?, 'b', 'SYNCED', ?, '', ?, ?, 1, ?, 0, 0)",
                arrayOf<Any?>(id, "https://x/l/$id.ics", summary, completed, completedAt, quantity),
            )
            // Mehl is still done; Zucker was opened again after its tick-off; Salz was ticked off without quantity.
            task(1, "Mehl", 1, done, "1 kg")
            task(2, "Zucker", 0, null, "500 g")
            task(3, "Salz", 1, done, null)
            listOf("Mehl", "Zucker", "Salz").forEach {
                db.execSQL(
                    "INSERT INTO purchase (listId, name, boughtAt) VALUES (1, ?, ?)",
                    arrayOf<Any?>(it, if (it == "Zucker") done - 1000 else done),
                )
            }
        }

        val migrated = migrations.runMigrationsAndValidate(name, 11, true, MIGRATION_10_11)
        fun strings(sql: String): List<String> = migrated.query(sql).use {
            buildList { while (it.moveToNext()) add(it.getString(0)) }
        }
        val before = strings("SELECT name || '=' || IFNULL(quantity, '-') FROM purchase ORDER BY name")
        migrated.execSQL("UPDATE tasks SET completed = 1, completedAt = ${done + 1000} WHERE localId = 2")
        val after = strings("SELECT name || '=' || IFNULL(quantity, '-') FROM purchase ORDER BY name, boughtAt")
        val triggers = strings("SELECT name FROM sqlite_master WHERE type = 'trigger' ORDER BY name")
        migrated.close()
        RuntimeEnvironment.getApplication().deleteDatabase(name)

        assertEquals(listOf("Mehl=1 kg", "Salz=-", "Zucker=-"), before)
        assertEquals(listOf("Mehl=1 kg", "Salz=-", "Zucker=-", "Zucker=500 g"), after)
        assertEquals(PurchaseTriggers.names.sorted(), triggers)
    }

    @Test
    fun aNewDatabaseHasTheTriggers() {
        val triggers = database.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type = 'trigger'")
            .use { buildList { while (it.moveToNext()) add(it.getString(0)) } }

        assertTrue(triggers.containsAll(PurchaseTriggers.names))
    }
}

/** A clock the test moves forward. */
private class MovableClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = now
}
