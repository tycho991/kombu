package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.relations
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.caldavclient.taskHref
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.LocalTaskStore
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.choreSchedule
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Brings the chore list in line after a successful pull (design D6, D8 and D9 of household-chores, D7 of
 * fixed-month-and-anytime-chores): chores of every schedule ticked off in another app become a completion entry and
 * open again, completion entries older than a year are marked for deletion, and a missing display name is fetched.
 * The push of the same sync uploads what it changed.
 */
internal class ChoreReconcile(
    private val store: LocalTaskStore,
    private val clock: Clock,
    private val zone: () -> ZoneId,
    private val displayName: DisplayNameSource?,
) {
    suspend fun run() {
        val list = store.lists().firstOrNull { it.purpose == TaskListPurpose.CHORES } ?: return
        if (list.state != TaskListState.ACTIVE || !list.writable) return
        val all = store.tasks(list.localId)
        val rows = all.filter { it.state == TaskState.SYNCED }
        val parsed = rows.mapNotNull { row -> row.base?.let { VTodo.parse(it, clock) }?.let { row to it } }
        val hrefs = all.map { it.href }.toSet()
        val completed = parsed.filter { (_, todo) -> todo.isCompletedChore() }
        // Read only when a chore was completed elsewhere. An entry marked for deletion records nothing; one at the
        // same href still blocks through [hrefs], as it is the same completion, undone or pruned.
        val recorded = if (completed.isEmpty()) {
            emptySet()
        } else {
            all.filter { it.state != TaskState.DELETED }
                .mapNotNull { row -> row.shown?.let { VTodo.parse(it, clock) } }
                .filter { it.isCompletionEntry }
                .mapNotNull { entry -> entry.completed?.let { it.truncatedTo(ChronoUnit.SECONDS) to entry.choreUid() } }
                .toSet()
        }
        completed.forEach { (row, todo) -> recordCompletion(list, row, todo, hrefs, recorded) }
        prune(parsed.filter { (_, todo) -> todo.isCompletionEntry })
        if (displayName != null && displayName.storedDisplayName() == null) displayName.refreshDisplayName()
    }

    /**
     * Records the completion of [chore] from another app and reopens it, in one transaction (design D6 of
     * household-chores, D7 of fixed-month-and-anytime-chores). No entry is added when its href is in [hrefs], or when
     * [recorded] holds one for the chore at the same second, such as the one of an older Kombu that showed an anytime
     * chore as a one-off task.
     */
    private suspend fun recordCompletion(
        list: LocalTaskList,
        row: LocalTask,
        chore: VTodo,
        hrefs: Set<String>,
        recorded: Set<Pair<Instant, String?>>,
    ) {
        val schedule = chore.choreSchedule() ?: return
        val choreUid = chore.uid ?: return
        // Every device must name the entry alike: without COMPLETED, the server's LAST-MODIFIED stands in for it.
        val at = (chore.completed ?: chore.lastModified ?: clock.instant()).truncatedTo(ChronoUnit.SECONDS)
        val uid = "$choreUid-done-${UTC_BASIC.format(at)}"
        val href = list.remote().taskHref(uid).toString()
        val entry = VTodo.new(uid, chore.summary.orEmpty(), clock).apply {
            complete(at)
            addRelation(choreUid, RelationType.SIBLING)
            isCompletionEntry = true
            effort = Effort.parse(chore.effort).format()
        }
        val due = schedule.nextAfter(at.atZone(zone()).toLocalDate())
        val current = chore.dueDate(zone())
        chore.reopen()
        chore.setDueDate(if (due != null && current != null && current.isAfter(due)) current else due, zone())
        val now = clock.millis()
        val known = href in hrefs || (at to choreUid) in recorded
        store.transaction {
            // A completion recorded like a tick: a due date moved meanwhile on the server merges to the later one.
            val reopened = row.copy(local = chore.toIcs(), state = TaskState.CHANGED, localChangeAt = now)
            if (store.replace(row, reopened.copy(dueFromTick = due != null)) && !known) {
                store.insert(
                    LocalTask(
                        listId = list.localId,
                        href = href,
                        local = entry.toIcs(),
                        state = TaskState.CREATED,
                        localChangeAt = now,
                    ),
                )
            }
        }
    }

    /** Marks up to [PRUNE_LIMIT] completion entries older than a year by the app's clock as deletes (design D9). */
    private suspend fun prune(entries: List<Pair<LocalTask, VTodo>>) {
        val limit = clock.instant().minus(KEEP)
        val now = clock.millis()
        entries.mapNotNull { (row, todo) -> todo.completed?.takeIf { it.isBefore(limit) }?.let { row to it } }
            .sortedBy { (_, completed) -> completed }
            .take(PRUNE_LIMIT)
            .forEach { (row, _) -> store.replace(row, row.copy(state = TaskState.DELETED, localChangeAt = now)) }
    }

    private fun VTodo.isCompletedChore(): Boolean =
        !isCompletionEntry && choreSchedule() != null && (status == TaskStatus.COMPLETED || completed != null)

    /** The unique id of the chore of this completion entry: its sibling relation, else its first relation. */
    private fun VTodo.choreUid(): String? =
        (relations.firstOrNull { it.type == RelationType.SIBLING } ?: relations.firstOrNull())?.uid

    private companion object {
        val UTC_BASIC: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        val KEEP: Duration = Duration.ofDays(365)
        const val PRUNE_LIMIT = 200
    }
}
