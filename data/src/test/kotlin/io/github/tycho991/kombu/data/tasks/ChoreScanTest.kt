package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.interval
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Tasks 3.1 and 3.2 of chores-by-tag: scanning the tag of a chore ticks it off unless it was just done, and rooms are
 * found by name (spec chore-tags, design D3).
 */
@RunWith(RobolectricTestRunner::class)
class ChoreScanTest {
    /** A clock the test moves on. */
    private class MovingClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = now
    }

    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private val clock = MovingClock(Instant.parse("2026-11-30T10:00:00Z"))
    private var uids = 0
    private val repository = ChoreRepository(database, clock, { ZoneOffset.UTC }) { "kombu-${++uids}" }
    private val today = LocalDate.of(2026, 11, 30)
    private val weekly = ChoreInterval(1, IntervalUnit.WEEKS)
    private val alex = DonePerson("alex", "Alex")
    private val sam = DonePerson("sam", "Sam")

    @After
    fun close() {
        database.close()
    }

    private suspend fun list(writable: Boolean = true): Long = database.taskListDao().insert(
        taskList("haushalt-${++uids}").copy(writable = writable, purpose = TaskListPurpose.CHORES).toEntity(),
    )

    private suspend fun task(localId: Long): LocalTask = checkNotNull(
        database.taskDao().byLocalId(localId)?.let { row ->
            store.tasks(row.listId).firstOrNull { it.localId == localId }
        },
    )

    private suspend fun todo(localId: Long): VTodo = checkNotNull(VTodo.parse(checkNotNull(task(localId).shown)))

    private suspend fun uid(localId: Long): String = checkNotNull(todo(localId).uid)

    private suspend fun add(
        listId: Long,
        name: String,
        due: LocalDate? = today,
        schedule: ChoreSchedule = ChoreSchedule.Every(weekly),
        room: String = "Kitchen",
    ): Long = (repository.add(listId, ChoreValues(name, room, schedule, Effort.MEDIUM, due)) as EditResult.Done).localId

    private suspend fun completions(listId: Long) = repository.completions(listId).first()

    private fun later(minutes: Long) {
        clock.now = clock.now.plus(Duration.ofMinutes(minutes))
    }

    @Test
    fun scanningADueChoreTicksItOffForThePerson() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink")

        val result = repository.scan(haushalt, uid(sink), alex)

        assertEquals("Clean the sink", (result as ScanResult.Done).name)
        assertEquals(today.plusWeeks(1), todo(sink).dueDate(ZoneOffset.UTC))
        assertEquals(listOf("alex"), completions(haushalt).map { it.login })
    }

    @Test
    fun aChoreNotDueYetIsTickedOffAndDueOneIntervalFromToday() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink", due = today.plusDays(5))

        assertTrue(repository.scan(haushalt, uid(sink), alex) is ScanResult.Done)
        assertEquals(today.plusWeeks(1), todo(sink).dueDate(ZoneOffset.UTC))
    }

    @Test
    fun anytimeChoresAndChoresOnFixedMonthsAreTickedOffByTheirSchedule() = runTest {
        val haushalt = list()
        val bin = add(haushalt, "Clean the bin", due = null, schedule = ChoreSchedule.Anytime)
        val gutter = add(
            haushalt,
            "Clear the gutter",
            schedule = ChoreSchedule.InMonths(FixedMonths(setOf(Month.APRIL, Month.OCTOBER))),
        )

        assertTrue(repository.scan(haushalt, uid(bin), alex) is ScanResult.Done)
        assertTrue(repository.scan(haushalt, uid(gutter), alex) is ScanResult.Done)

        assertNull(todo(bin).dueDate(ZoneOffset.UTC))
        assertEquals(LocalDate.of(2027, 4, 1), todo(gutter).dueDate(ZoneOffset.UTC))
        assertEquals(2, completions(haushalt).size)
    }

    @Test
    fun aScanIsUndoneLikeATick() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink", due = today.minusDays(2))

        val done = repository.scan(haushalt, uid(sink), alex) as ScanResult.Done
        assertTrue(repository.undo(done.tick))

        assertEquals(today.minusDays(2), todo(sink).dueDate(ZoneOffset.UTC))
        assertTrue(completions(haushalt).isEmpty())
    }

    @Test
    fun aSecondScanWithinTenMinutesRecordsNothingAndAfterwardsItCounts() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink")
        val first = clock.now
        repository.scan(haushalt, uid(sink), alex)
        val due = todo(sink).dueDate(ZoneOffset.UTC)

        later(5)
        val again = repository.scan(haushalt, uid(sink), alex)

        assertEquals(ScanResult.JustDone("Clean the sink", "alex", "Alex", first), again)
        assertEquals(1, completions(haushalt).size)
        assertEquals(due, todo(sink).dueDate(ZoneOffset.UTC))

        later(6)
        assertTrue(repository.scan(haushalt, uid(sink), alex) is ScanResult.Done)
        assertEquals(2, completions(haushalt).size)
    }

    @Test
    fun aChoreSomeoneElseJustDidIsNotDoneAgain() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink")
        val samsTime = clock.now
        repository.tick(sink, sam)
        later(3)

        val result = repository.scan(haushalt, uid(sink), alex)

        assertEquals(ScanResult.JustDone("Clean the sink", "sam", "Sam", samsTime), result)
        assertEquals(listOf("sam"), completions(haushalt).map { it.login })
    }

    @Test
    fun tagsOfDeletedChoresUnknownIdsOneOffTasksAndCompletionsAreNotInTheList() = runTest {
        val haushalt = list()
        val hob = add(haushalt, "Wipe the hob")
        val hobUid = uid(hob)
        repository.delete(hob)
        val lamp = checkNotNull(store.insert(synced(haushalt, "lamp", "Change the lamp"))).localId
        val sink = add(haushalt, "Clean the sink")
        val entry = (repository.tick(sink, alex) as TickResult.Done).tick.completionId
        later(20)

        assertEquals(ScanResult.NotInList, repository.scan(haushalt, hobUid, alex))
        assertEquals(ScanResult.NotInList, repository.scan(haushalt, "unknown", alex))
        assertEquals(ScanResult.NotInList, repository.scan(haushalt, uid(lamp), alex))
        assertEquals(ScanResult.NotInList, repository.scan(haushalt, uid(entry), alex))
        assertEquals(ScanResult.NotInList, repository.scan(list(), uid(sink), alex))
        assertEquals(1, completions(haushalt).size)
    }

    @Test
    fun choresInConflictOrInAReadOnlyListAreRefused() = runTest {
        val haushalt = list()
        val sink = add(haushalt, "Clean the sink")
        database.taskDao().update(
            task(sink).copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED).toEntity(),
        )
        val readOnly = list(writable = false)
        val hob = checkNotNull(store.insert(synced(readOnly, "hob", "Wipe the hob").copy(base = choreIcs("hob"))))

        assertEquals(
            ScanResult.Refused("Clean the sink", EditResult.InConflict),
            repository.scan(haushalt, uid(sink), alex),
        )
        assertEquals(ScanResult.Refused("Wipe the hob", EditResult.ReadOnly), repository.scan(readOnly, "hob", alex))
        assertEquals(TaskState.SYNCED, task(hob.localId).state)
        assertTrue(completions(haushalt).isEmpty() && completions(readOnly).isEmpty())
    }

    // Task 3.2: rooms by name

    @Test
    fun roomsAreFoundByTheirCurrentName() = runTest {
        val haushalt = list()
        add(haushalt, "Clean the sink", room = "Bath")
        val lamp = VTodo.new("lamp", "Change the lamp", clock).apply { categories = listOf("Hall") }.toIcs()
        store.insert(synced(haushalt, "lamp", "Change the lamp").copy(base = lamp))

        assertTrue(repository.hasRoom(haushalt, "Bath"))
        assertTrue(repository.hasRoom(haushalt, "Hall"))
        assertFalse(repository.hasRoom(haushalt, "Cellar"))

        repository.renameRoom(haushalt, "Bath", "Bathroom")

        assertFalse(repository.hasRoom(haushalt, "Bath"))
        assertTrue(repository.hasRoom(haushalt, "Bathroom"))
        assertFalse(repository.hasRoom(list(), "Bathroom"))
    }

    /** A synced weekly chore [uid] named `Wipe the hob`, as another device uploaded it. */
    private fun choreIcs(uid: String): String = VTodo.new(uid, "Wipe the hob", clock).apply {
        categories = listOf("Kitchen")
        interval = weekly.format()
    }.toIcs()
}
