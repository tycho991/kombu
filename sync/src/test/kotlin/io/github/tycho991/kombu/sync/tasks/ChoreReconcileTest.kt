package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.TaskRelation
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.relations
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Task 5.2 of household-chores: chores ticked off in other apps, pruning old completion entries, and the display name
 * (design D6, D8 and D9). Task 4.1 of fixed-month-and-anytime-chores: chores of every schedule, and no second entry
 * for the same completion (design D7).
 */
class ChoreReconcileTest : TaskSyncTestBase() {
    private val names = object : DisplayNameSource {
        var stored: String? = null
        var refreshes = 0

        override suspend fun storedDisplayName(): String? = stored

        override suspend fun refreshDisplayName() {
            refreshes++
            stored = "Alex"
        }
    }
    override val displayName: DisplayNameSource = names
    override val millis: () -> Long = { clock.millis() }
    private val completedAt = Instant.parse("2026-11-28T09:15:00Z")
    private val entryUid = "sink-done-20261128T091500Z"

    /** The weekly chore `Clean the sink` due on [due], ticked off in another app at [completedAt]. */
    private fun completedElsewhere(path: String, due: LocalDate) {
        val chore = VTodo.new("sink", "Clean the sink", clock).apply {
            categories = listOf("Kitchen")
            interval = "P1W"
            effort = "3"
            setDueDate(due, ZoneOffset.UTC)
            complete(completedAt)
        }
        server.putObject(path, "sink.ics", chore.toIcs())
    }

    private fun entryOnServer(path: String, uid: String, completed: Instant) {
        val entry = VTodo.new(uid, "Clean the sink", clock).apply {
            complete(completed)
            addRelation("sink", RelationType.SIBLING)
            isCompletionEntry = true
        }
        server.putObject(path, "$uid.ics", entry.toIcs())
    }

    private fun completions(path: String): List<VTodo> = server.stored.getValue(path).objects.values
        .mapNotNull { VTodo.parse(it.ics) }
        .filter { it.isCompletionEntry }

    @Test
    fun aChoreTickedOffInAnotherAppBecomesACompletionAndOpensAgain() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        completedElsewhere(path, LocalDate.of(2026, 11, 25))

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        val chore = checkNotNull(onServer(path, "sink"))
        assertEquals(TaskStatus.NEEDS_ACTION, chore.status)
        assertNull(chore.completed)
        assertEquals(LocalDate.of(2026, 12, 5), chore.dueDate(ZoneOffset.UTC))
        val entry = checkNotNull(onServer(path, entryUid))
        assertTrue(entry.isCompletionEntry)
        assertEquals(completedAt, entry.completed)
        assertEquals("Clean the sink", entry.summary)
        assertEquals(listOf(TaskRelation("sink", RelationType.SIBLING)), entry.relations)
        assertNull(entry.donePerson)
        assertEquals("3", entry.effort)
        assertTrue(store.all.all { it.state == TaskState.SYNCED && !it.dueFromTick })
    }

    @Test
    fun aChoreOnFixedMonthsCompletedElsewhereIsDueByItsMonths() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val chore = VTodo.new("sink", "Clean the sink", clock).apply {
            months = "4,10"
            interval = "P6M"
            setDueDate(LocalDate.of(2026, 10, 1), ZoneOffset.UTC)
            complete(completedAt)
        }
        server.putObject(path, "sink.ics", chore.toIcs())

        sync()

        val reopened = checkNotNull(onServer(path, "sink"))
        assertEquals(TaskStatus.NEEDS_ACTION, reopened.status)
        assertEquals(LocalDate.of(2027, 4, 1), reopened.dueDate(ZoneOffset.UTC))
        assertEquals("4,10", reopened.months)
        assertEquals(listOf(entryUid), completions(path).map { it.uid })
    }

    @Test
    fun anAnytimeChoreCompletedElsewhereOpensAgainWithoutDueDate() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val chore = VTodo.new("sink", "Clean the sink", clock).apply {
            isAnytime = true
            // Another app may give it a due date when ticking it off.
            setDueDate(LocalDate.of(2026, 11, 28), ZoneOffset.UTC)
            complete(completedAt)
        }
        server.putObject(path, "sink.ics", chore.toIcs())

        sync()

        val reopened = checkNotNull(onServer(path, "sink"))
        assertEquals(TaskStatus.NEEDS_ACTION, reopened.status)
        assertNull(reopened.completed)
        assertNull(reopened.dueDate(ZoneOffset.UTC))
        assertTrue(reopened.isAnytime)
        assertEquals(listOf(entryUid), completions(path).map { it.uid })
        assertTrue(store.all.all { it.state == TaskState.SYNCED && !it.dueFromTick })
    }

    @Test
    fun tickedOffByAnOlderKombu() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val chore = VTodo.new("sink", "Clean the sink", clock).apply {
            isAnytime = true
            complete(completedAt)
        }
        server.putObject(path, "sink.ics", chore.toIcs())
        val entry = VTodo.new("older-entry", "Clean the sink", clock).apply {
            complete(completedAt)
            addRelation("sink", RelationType.SIBLING)
            isCompletionEntry = true
            donePerson = DonePerson("sam", "Sam")
        }
        server.putObject(path, "older-entry.ics", entry.toIcs())

        sync()

        val reopened = checkNotNull(onServer(path, "sink"))
        assertEquals(TaskStatus.NEEDS_ACTION, reopened.status)
        assertNull(reopened.dueDate(ZoneOffset.UTC))
        assertEquals(listOf("older-entry"), completions(path).map { it.uid })
        assertEquals(DonePerson("sam", "Sam"), completions(path).single().donePerson)
    }

    @Test
    fun anEntryAtAnotherTimeDoesNotCount() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        completedElsewhere(path, LocalDate.of(2026, 11, 25))
        entryOnServer(path, "earlier", completedAt.minusSeconds(1))

        sync()

        assertEquals(setOf("earlier", entryUid), completions(path).map { it.uid }.toSet())
    }

    @Test
    fun anUndoneEntryDoesNotCount() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        entryOnServer(path, "undone", completedAt)
        sync()
        val undone = store.all.single { it.href.endsWith("undone.ics") }
        store.edit(undone, undone.copy(local = null, state = TaskState.DELETED, localChangeAt = 1))
        completedElsewhere(path, LocalDate.of(2026, 11, 25))

        sync()

        assertEquals(listOf(entryUid), completions(path).map { it.uid })
    }

    @Test
    fun aLaterDueDateStays() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        completedElsewhere(path, LocalDate.of(2026, 12, 20))

        sync()

        assertEquals(LocalDate.of(2026, 12, 20), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
        assertEquals(1, completions(path).size)
    }

    @Test
    fun twoDevicesSeeingTheSameCompletionLeaveOneEntry() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        completedElsewhere(path, LocalDate.of(2026, 11, 25))
        val other = InMemoryTaskStore()
        chosen(other, path, "Haushalt", purpose = TaskListPurpose.CHORES)
        // The other device pulls, reconciles and uploads while this one has reconciled but not pushed yet.
        store.duringPush = { assertEquals(SyncResult.Success, engineFor(other).run()) }

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(listOf(entryUid), completions(path).map { it.uid })
        assertEquals(LocalDate.of(2026, 12, 5), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
        assertTrue(store.all.all { it.state == TaskState.SYNCED })
        assertTrue(other.all.all { it.state == TaskState.SYNCED })
    }

    @Test
    fun withoutACompletionTimeTheLastChangeNamesTheEntryOnEveryDevice() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val chore = VTodo.new("sink", "Clean the sink", Clock.fixed(completedAt, ZoneOffset.UTC)).apply {
            interval = "P1W"
            setDueDate(LocalDate.of(2026, 11, 25), ZoneOffset.UTC)
            complete(completedAt)
        }
        // An app that sets the status only, with its LAST-MODIFIED at the time it was ticked off.
        server.putObject(path, "sink.ics", chore.toIcs().replace(Regex("""COMPLETED:[0-9TZ]+\r?\n"""), ""))

        sync()

        assertEquals(listOf(entryUid), completions(path).map { it.uid })
        assertEquals(LocalDate.of(2026, 12, 5), onServer(path, "sink")?.dueDate(ZoneOffset.UTC))
    }

    @Test
    fun choresInShoppingListsAreLeftAlone() = runTest {
        val (path, _) = shared()
        completedElsewhere(path, LocalDate.of(2026, 11, 25))

        sync()

        assertEquals(TaskStatus.COMPLETED, onServer(path, "sink")?.status)
        assertEquals(emptyList<VTodo>(), completions(path))
        assertEquals(0, names.refreshes)
    }

    @Test
    fun entriesOlderThanAYearArePruned() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        entryOnServer(path, "old", Instant.parse("2025-10-30T08:00:00Z"))
        entryOnServer(path, "recent", Instant.parse("2025-12-30T08:00:00Z"))

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(listOf("recent"), completions(path).map { it.uid })
        assertEquals(1, store.all.size)
    }

    @Test
    fun atMostTwoHundredEntriesArePrunedPerSync() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        val start = Instant.parse("2025-01-01T08:00:00Z")
        repeat(PRUNE_LIMIT + 1) { entryOnServer(path, "old-$it", start.plusSeconds(it.toLong())) }

        sync()

        assertEquals(listOf("old-$PRUNE_LIMIT"), completions(path).map { it.uid })
    }

    @Test
    fun nothingIsPrunedOrReconciledInAReadOnlyList() = runTest {
        val (path, _) = shared("Haushalt", writable = false, purpose = TaskListPurpose.CHORES)
        entryOnServer(path, "old", Instant.parse("2025-10-30T08:00:00Z"))
        completedElsewhere(path, LocalDate.of(2026, 11, 25))

        sync()

        assertEquals(2, server.stored.getValue(path).objects.size)
        assertEquals(TaskStatus.COMPLETED, onServer(path, "sink")?.status)
        assertTrue(store.all.all { it.state == TaskState.SYNCED })
    }

    @Test
    fun aFailedDeleteStaysPending() = runTest {
        val (path, _) = shared("Haushalt", purpose = TaskListPurpose.CHORES)
        entryOnServer(path, "old", Instant.parse("2025-10-30T08:00:00Z"))
        server.fail(SERVER_ERROR) { it.method == "DELETE" }

        val (result, _) = sync()

        assertTrue(result is SyncResult.Failed)
        assertEquals(TaskState.DELETED, store.all.single().state)
        assertEquals(1, completions(path).size)
    }

    @Test
    fun aMissingDisplayNameIsFetchedOnce() = runTest {
        shared("Haushalt", purpose = TaskListPurpose.CHORES)

        sync()
        sync()

        assertEquals(1, names.refreshes)
    }

    private companion object {
        const val PRUNE_LIMIT = 200
        const val SERVER_ERROR = 500
    }
}
