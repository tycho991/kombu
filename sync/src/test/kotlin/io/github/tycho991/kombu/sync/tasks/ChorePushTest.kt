package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Task 5.1 of household-chores: after a tick, a due date changed on both sides merges to the later one, and a
 * completion entry at a taken address counts as done (design D6 and D7).
 */
class ChorePushTest : TaskSyncTestBase() {
    private val may5 = LocalDate.of(2026, 5, 5)

    /** A chore list with the weekly chore `Clean the sink` due on [due], synced once. */
    private suspend fun sink(due: LocalDate): Pair<String, LocalTask> {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val chore = VTodo.new("sink", "Clean the sink", clock).apply {
            categories = listOf("Kitchen")
            interval = "P1W"
            setDueDate(due, ZoneOffset.UTC)
        }
        server.putObject(path, "sink.ics", chore.toIcs())
        sync()
        return path to checkNotNull(store.task("Clean the sink"))
    }

    private fun entry(uid: String, person: DonePerson?, at: Instant): VTodo =
        VTodo.new(uid, "Clean the sink", clock).apply {
            complete(at)
            addRelation("sink", RelationType.SIBLING)
            isCompletionEntry = true
            donePerson = person
        }

    /** Ticks the chore off on the device on [day], as `ChoreRepository.tick` stores it. */
    private fun tick(path: String, chore: LocalTask, day: LocalDate, uid: String) {
        val todo = checkNotNull(VTodo.parse(checkNotNull(chore.shown), clock))
        todo.setDueDate(day.plusWeeks(1), ZoneOffset.UTC)
        store.edit(
            chore,
            chore.copy(local = todo.toIcs(), state = TaskState.CHANGED, localChangeAt = 1, dueFromTick = true),
        )
        store.add(
            LocalTask(
                listId = chore.listId,
                href = href(path, uid),
                local = entry(uid, DonePerson("alex", "Alex"), day.atStartOfDay().toInstant(ZoneOffset.UTC)).toIcs(),
                state = TaskState.CREATED,
                localChangeAt = 1,
            ),
        )
    }

    /** Another member ticks the chore off on [day] and uploads it. */
    private fun tickedElsewhere(path: String, day: LocalDate, uid: String) {
        val chore = checkNotNull(onServer(path, "sink")).apply { setDueDate(day.plusWeeks(1), ZoneOffset.UTC) }
        server.putObject(path, "sink.ics", chore.toIcs())
        val at = day.atStartOfDay().toInstant(ZoneOffset.UTC)
        server.putObject(path, "$uid.ics", entry(uid, DonePerson("sam", "Sam"), at).toIcs())
    }

    private fun completionsOnServer(path: String): List<VTodo> = server.stored.getValue(path).objects.values
        .mapNotNull { VTodo.parse(it.ics) }
        .filter { it.isCompletionEntry }

    @Test
    fun tickedOffOnTwoPhonesKeepsTheLaterDueDateAndBothCompletions() = runTest {
        val (path, chore) = sink(may5.minusDays(2))
        tick(path, chore, may5, "done-alex")
        tickedElsewhere(path, may5.plusDays(1), "done-sam")

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(LocalDate.of(2026, 5, 13), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
        val stored = checkNotNull(store.byHref(href(path, "sink")))
        assertEquals(TaskState.SYNCED, stored.state)
        assertNull(stored.conflict)
        assertFalse(stored.dueFromTick)
        assertEquals(
            setOf("alex", "sam"),
            completionsOnServer(path).mapNotNull { it.donePerson?.login }.toSet(),
        )
        assertTrue(store.all.all { it.state == TaskState.SYNCED })
    }

    @Test
    fun aLaterDueDateHereWinsToo() = runTest {
        val (path, chore) = sink(may5.minusDays(2))
        tickedElsewhere(path, may5, "done-sam")
        tick(path, chore, may5.plusDays(1), "done-alex")

        sync()

        assertEquals(LocalDate.of(2026, 5, 13), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
        assertEquals(TaskState.SYNCED, store.byHref(href(path, "sink"))?.state)
    }

    @Test
    fun aDueDateEditedByHandOnBothSidesBecomesAConflict() = runTest {
        val (path, chore) = sink(may5)
        val todo = checkNotNull(VTodo.parse(checkNotNull(chore.shown), clock))
        todo.setDueDate(LocalDate.of(2026, 6, 1), ZoneOffset.UTC)
        store.edit(chore, chore.copy(local = todo.toIcs(), state = TaskState.CHANGED, localChangeAt = 1))
        val theirs = checkNotNull(onServer(path, "sink")).apply {
            setDueDate(LocalDate.of(2026, 6, 3), ZoneOffset.UTC)
        }
        server.putObject(path, "sink.ics", theirs.toIcs())

        sync()

        val stored = checkNotNull(store.byHref(href(path, "sink")))
        assertEquals(TaskState.CONFLICT to TaskConflict.BOTH_CHANGED, stored.state to stored.conflict)
        assertEquals(LocalDate.of(2026, 6, 3), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
    }

    @Test
    fun aCompletionEntryAtATakenAddressIsDone() = runTest {
        val (path, chore) = sink(may5)
        val uid = "sink-done-20260505T080000Z"
        val at = Instant.parse("2026-05-05T08:00:00Z")
        val local = entry(uid, null, at)
        store.add(
            LocalTask(
                listId = chore.listId,
                href = href(path, uid),
                local = local.toIcs(),
                state = TaskState.CREATED,
                localChangeAt = 1,
            ),
        )
        // The other device wrote the same completion first, with a later stamp and its own text.
        val theirs = entry(uid, null, at).apply { summary = "Clean the sink and tap" }
        server.putObject(path, "$uid.ics", theirs.toIcs())
        val puts = server.puts.size

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        val stored = checkNotNull(store.byHref(href(path, uid)))
        assertEquals(TaskState.SYNCED, stored.state)
        assertNull(stored.conflict)
        assertEquals("Clean the sink and tap", stored.shown?.let { VTodo.parse(it)?.summary })
        assertEquals(puts, server.puts.size)
        assertEquals(1, completionsOnServer(path).size)
    }

    @Test
    fun removingACompletionEntryChangedOnTheServerKeepsTheServerVersion() = runTest {
        val (path, _) = sink(may5)
        val at = may5.atStartOfDay().toInstant(ZoneOffset.UTC)
        server.putObject(path, "done-1.ics", entry("done-1", DonePerson("alex", "Alex"), at).toIcs())
        sync()
        val synced = checkNotNull(store.all.single { VTodo.parse(checkNotNull(it.shown))?.isCompletionEntry == true })
        store.edit(synced, synced.copy(state = TaskState.DELETED, localChangeAt = 1))
        server.putObject(path, "done-1.ics", entry("done-1", DonePerson("sam", "Sam"), at).toIcs())

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals("sam", onServer(path, "done-1")?.donePerson?.login)
        val kept = store.all.single { it.href == synced.href }
        assertEquals(TaskState.SYNCED to null, kept.state to kept.conflict)
        assertEquals("sam", VTodo.parse(checkNotNull(kept.shown))?.donePerson?.login)
    }
}
