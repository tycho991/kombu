package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.FixedMonths
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.db.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset

/**
 * Tasks 3.3 and 3.4 of fixed-month-and-anytime-chores: rooms, last done, ticking, undo and saving by schedule (spec
 * household-chores, design D5, D6 and D8).
 */
@RunWith(RobolectricTestRunner::class)
class ScheduledChoresTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private var uids = 0
    private val clock = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC)
    private val repository = ChoreRepository(database, clock, { ZoneOffset.UTC }) { "kombu-${++uids}" }
    private val today = LocalDate.of(2026, 12, 9)
    private val alex = DonePerson("alex", "Alex")
    private val aprilAndOctober = ChoreSchedule.InMonths(FixedMonths(setOf(Month.APRIL, Month.OCTOBER)))
    private val weekly = ChoreSchedule.Every(ChoreInterval(1, IntervalUnit.WEEKS))

    @After
    fun close() {
        database.close()
    }

    private suspend fun list(): Long =
        database.taskListDao().insert(taskList("haushalt").copy(purpose = TaskListPurpose.CHORES).toEntity())

    private suspend fun task(localId: Long): LocalTask? = database.taskDao().byLocalId(localId)?.let {
        store.tasks(it.listId).firstOrNull { task -> task.localId == localId }
    }

    private suspend fun todo(localId: Long): VTodo = checkNotNull(VTodo.parse(checkNotNull(task(localId)?.shown)))

    private suspend fun rooms(listId: Long) = repository.rooms(listId, today).first()

    private suspend fun chore(listId: Long, name: String) =
        rooms(listId).flatMap { it.chores }.single { it.name == name }

    /** A synced task in [listId], as another device would have uploaded it. */
    private suspend fun synced(listId: Long, uid: String, name: String, setUp: VTodo.() -> Unit = {}): Long {
        val todo = VTodo.new(uid, name, taskClock).apply {
            categories = listOf("Kitchen")
            setUp()
        }
        val task = LocalTask(
            listId = listId,
            href = "$LIST_HREF$uid.ics",
            base = todo.toIcs(),
            baseEtag = "\"$uid-1\"",
            state = TaskState.SYNCED,
        )
        return checkNotNull(store.insert(task)).localId
    }

    private suspend fun anytime(listId: Long, uid: String, name: String) =
        synced(listId, uid, name) { isAnytime = true }

    private suspend fun every(listId: Long, uid: String, name: String, days: Int, due: LocalDate) =
        synced(listId, uid, name) {
            interval = "P${days}D"
            setDueDate(due, ZoneOffset.UTC)
        }

    private suspend fun completion(listId: Long, uid: String, chore: String, at: Instant) =
        synced(listId, uid, "done") {
            complete(at)
            addRelation(chore, RelationType.SIBLING)
            isCompletionEntry = true
        }

    // Rooms

    @Test
    fun orderInARoom() = runTest {
        val haushalt = list()
        every(haushalt, "a", "Fine", 10, today.plusDays(8))
        every(haushalt, "b", "Overdue", 10, today.minusDays(3))
        every(haushalt, "c", "Soon", 10, today.plusDays(2))
        anytime(haushalt, "bin", "Clean the bin")
        anytime(haushalt, "larder", "Air the larder")
        synced(haushalt, "lamp", "Change the lamp")

        val kitchen = rooms(haushalt).single()

        assertEquals(
            listOf("Overdue", "Soon", "Fine", "Air the larder", "Clean the bin", "Change the lamp"),
            kitchen.chores.map { it.name },
        )
        val urgencies = kitchen.chores.mapNotNull { it.urgency?.value }
        assertEquals(listOf(13L, 8L, 2L), urgencies.map { Math.round(it * 10) })
    }

    @Test
    fun anytimeChoresDoNotCount() = runTest {
        val haushalt = list()
        every(haushalt, "a", "Wipe the hob", 10, today.plusDays(5))
        anytime(haushalt, "bin", "Clean the bin")

        val kitchen = rooms(haushalt).single()

        assertEquals(0.5, kitchen.progress.progress, 1e-9)
        assertEquals(0, kitchen.progress.dueCount)
        val bin = kitchen.chores.single { it.anytime }
        assertNull(bin.urgency)
        assertNull(bin.due)
        assertFalse(bin.oneOff)
    }

    @Test
    fun lastDoneOfAnAnytimeChore() = runTest {
        val haushalt = list()
        anytime(haushalt, "bin", "Clean the bin")
        anytime(haushalt, "larder", "Air the larder")
        completion(haushalt, "done-1", "bin", Instant.parse("2026-05-02T08:00:00Z"))
        completion(haushalt, "done-2", "bin", Instant.parse("2026-05-20T18:00:00Z"))

        assertEquals(LocalDate.of(2026, 5, 20), chore(haushalt, "Clean the bin").lastDone)
        assertNull(chore(haushalt, "Air the larder").lastDone)
    }

    @Test
    fun aChoreOnFixedMonthsHasItsUrgency() = runTest {
        val haushalt = list()
        synced(haushalt, "swap", "Swap jackets") {
            months = "4,10"
            interval = "P6M"
            setDueDate(LocalDate.of(2027, 4, 1), ZoneOffset.UTC)
        }

        val swap = chore(haushalt, "Swap jackets")

        assertEquals(aprilAndOctober, swap.schedule)
        // 69 days since 1 October of 182 days until 1 April.
        assertEquals(69.0 / 182, checkNotNull(swap.urgency).value, 1e-9)
    }

    // Ticking off

    @Test
    fun tickingOffAChoreOnFixedMonths() = runTest {
        val haushalt = list()
        val swap = synced(haushalt, "swap", "Swap jackets") {
            months = "4,10"
            interval = "P6M"
            setDueDate(LocalDate.of(2026, 10, 1), ZoneOffset.UTC)
        }

        repository.tick(swap, alex)

        assertEquals(LocalDate.of(2027, 4, 1), todo(swap).dueDate(ZoneOffset.UTC))
        assertTrue(checkNotNull(task(swap)).dueFromTick)
        assertEquals("4,10", todo(swap).months)
    }

    @Test
    fun tickingOffAnAnytimeChore() = runTest {
        val haushalt = list()
        val bin = anytime(haushalt, "bin", "Clean the bin")
        val before = checkNotNull(task(bin))

        val tick = (repository.tick(bin, alex) as TickResult.Done).tick

        assertEquals(before, tick.before)
        assertEquals(tick.before, tick.after)
        assertEquals(before, task(bin))
        val shown = chore(haushalt, "Clean the bin")
        assertEquals(today, shown.lastDone)
        assertNull(shown.due)
        assertEquals(listOf("alex"), repository.completions(haushalt).first().map { it.login })
        val counts = database.taskViewDao().counts().first().single { it.listId == haushalt }
        assertEquals(1, counts.pending)

        assertTrue(repository.undo(tick))

        assertEquals(before, task(bin))
        assertNull(task(tick.completionId))
        assertEquals(emptyList<LocalTask>(), store.pending())
        assertNull(chore(haushalt, "Clean the bin").lastDone)
    }

    @Test
    fun tickingOffAnAnytimeChoreTellsARunningSync() = runTest {
        val haushalt = list()
        val bin = anytime(haushalt, "bin", "Clean the bin")
        val before = store.localChangeSeq()

        repository.tick(bin, alex)

        assertTrue(store.localChangeSeq() > before)
    }

    @Test
    fun undoOfAnAnytimeTickIsRefusedForAChoreInConflict() = runTest {
        val haushalt = list()
        val bin = anytime(haushalt, "bin", "Clean the bin")
        val tick = (repository.tick(bin, alex) as TickResult.Done).tick
        database.taskDao().update(checkNotNull(task(bin)).copy(state = TaskState.CONFLICT).toEntity())

        assertFalse(repository.undo(tick))

        assertNull(task(tick.completionId))
    }

    @Test
    fun undoOfAnUploadedAnytimeTickDeletesOnlyTheEntry() = runTest {
        val haushalt = list()
        val bin = anytime(haushalt, "bin", "Clean the bin")
        val tick = (repository.tick(bin, alex) as TickResult.Done).tick
        val uploaded = checkNotNull(task(tick.completionId))
        database.taskDao().update(
            uploaded.copy(base = uploaded.local, local = null, state = TaskState.SYNCED).toEntity(),
        )

        assertTrue(repository.undo(tick))

        assertEquals(TaskState.SYNCED, task(bin)?.state)
        assertEquals(TaskState.DELETED, database.taskDao().byLocalId(tick.completionId)?.state)
        assertEquals(1, database.taskViewDao().counts().first().single { it.listId == haushalt }.pending)
    }

    @Test
    fun undoOfAChoreOnFixedMonthsRestoresItsDueDate() = runTest {
        val haushalt = list()
        val swap = synced(haushalt, "swap", "Swap jackets") {
            months = "4,10"
            setDueDate(LocalDate.of(2026, 10, 1), ZoneOffset.UTC)
        }
        val tick = (repository.tick(swap, alex) as TickResult.Done).tick
        repository.change(swap, ChoreValues("Swap the jackets", "Hall", aprilAndOctober, Effort.LIGHT, null))

        assertTrue(repository.undo(tick))

        assertEquals(LocalDate.of(2026, 10, 1), todo(swap).dueDate(ZoneOffset.UTC))
        assertEquals("Swap the jackets", todo(swap).summary)
    }

    // Saving

    @Test
    fun twiceAYear() = runTest {
        val haushalt = list()

        val swap = (
            repository.add(
                haushalt,
                ChoreValues("Swap jackets and shoes", "Hall", aprilAndOctober, Effort.MEDIUM, null),
            ) as EditResult.Done
            ).localId

        val todo = todo(swap)
        assertEquals(LocalDate.of(2027, 4, 1), todo.dueDate(ZoneOffset.UTC))
        assertEquals("4,10", todo.months)
        assertEquals("P6M", todo.interval)
        assertFalse(todo.isAnytime)
    }

    @Test
    fun addingAnAnytimeChore() = runTest {
        val haushalt = list()

        val bin = (
            repository.add(
                haushalt,
                ChoreValues("Clean the bin", "Kitchen", ChoreSchedule.Anytime, Effort.LIGHT, today),
            ) as EditResult.Done
            ).localId

        val todo = todo(bin)
        assertTrue(todo.isAnytime)
        assertNull(todo.dueDate(ZoneOffset.UTC))
        assertNull(todo.interval)
        assertNull(todo.months)
        assertEquals(listOf("Kitchen"), todo.categories)
        assertNull(todo.completed)
    }

    @Test
    fun fromIntervalToAnytime() = runTest {
        val haushalt = list()
        val bin = every(haushalt, "bin", "Clean the bin", 7, today)
        completion(haushalt, "done-1", "bin", Instant.parse("2026-12-01T08:00:00Z"))

        repository.change(bin, ChoreValues("Clean the bin", "Kitchen", ChoreSchedule.Anytime, Effort.MEDIUM, null))

        val todo = todo(bin)
        assertNull(todo.dueDate(ZoneOffset.UTC))
        assertNull(todo.interval)
        assertTrue(todo.isAnytime)
        assertEquals(1, repository.completions(haushalt).first().size)
        assertEquals(LocalDate.of(2026, 12, 1), chore(haushalt, "Clean the bin").lastDone)
    }

    @Test
    fun fromAnytimeToMonths() = runTest {
        val haushalt = list()
        val bin = anytime(haushalt, "bin", "Clean the bin")
        val januaryAndJuly = ChoreSchedule.InMonths(FixedMonths(setOf(Month.JANUARY, Month.JULY)))

        repository.change(bin, ChoreValues("Clean the bin", "Kitchen", januaryAndJuly, Effort.MEDIUM, null))

        val todo = todo(bin)
        assertEquals(LocalDate.of(2027, 1, 1), todo.dueDate(ZoneOffset.UTC))
        assertEquals("1,7", todo.months)
        assertEquals("P6M", todo.interval)
        assertFalse(todo.isAnytime)
    }

    @Test
    fun aChoreOnFixedMonthsKeepsItsDueDateWhileItsMonthsStay() = runTest {
        val haushalt = list()
        val swap = synced(haushalt, "swap", "Swap jackets") {
            months = "4,10"
            interval = "P6M"
            setDueDate(LocalDate.of(2027, 4, 15), ZoneOffset.UTC)
        }

        repository.change(swap, ChoreValues("Swap jackets", "Hall", aprilAndOctober, Effort.HEAVY, null))
        assertEquals(LocalDate.of(2027, 4, 15), todo(swap).dueDate(ZoneOffset.UTC))

        val march = ChoreSchedule.InMonths(FixedMonths(setOf(Month.MARCH)))
        repository.change(swap, ChoreValues("Swap jackets", "Hall", march, Effort.HEAVY, null))
        assertEquals(LocalDate.of(2027, 3, 1), todo(swap).dueDate(ZoneOffset.UTC))
        assertEquals("P12M", todo(swap).interval)
    }

    // Default due dates

    @Test
    fun defaultDueDates() {
        val monthly = ChoreSchedule.Every(ChoreInterval(1, IntervalUnit.MONTHS))
        val oct = LocalDate.of(2027, 10, 1)
        assertNull(defaultDue(weekly, today, ChoreSchedule.Anytime, today))
        assertEquals(today.plusWeeks(1), defaultDue(null, null, weekly, today))
        assertEquals(today.plusWeeks(1), defaultDue(ChoreSchedule.Anytime, null, weekly, today))
        assertEquals(today, defaultDue(null, today, weekly, today))
        assertEquals(LocalDate.of(2027, 4, 1), defaultDue(null, null, aprilAndOctober, today))
        assertEquals(oct, defaultDue(aprilAndOctober, oct, aprilAndOctober, today))
        assertEquals(LocalDate.of(2027, 4, 8), defaultDue(aprilAndOctober, oct, weekly, today))
        assertEquals(LocalDate.of(2027, 5, 1), defaultDue(aprilAndOctober, oct, monthly, today))
        assertEquals(LocalDate.of(2027, 4, 1), defaultDue(weekly, oct, aprilAndOctober, today))
    }
}
