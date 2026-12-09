package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.caldavclient.taskHref
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.LocalTaskStore
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Brings the chore list in line after a successful pull (design D6, D8 and D9 of household-chores): chores ticked
 * off in another app become a completion entry and open again, completion entries older than a year are marked
 * for deletion, and a missing display name is fetched. The push of the same sync uploads what it changed.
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
        val rows = store.tasks(list.localId).filter { it.state == TaskState.SYNCED }
        val parsed = rows.mapNotNull { row -> row.base?.let { VTodo.parse(it, clock) }?.let { row to it } }
        val hrefs = store.tasks(list.localId).map { it.href }.toSet()
        parsed.filter { (_, todo) -> todo.isCompletedChore() }.forEach { (row, todo) ->
            recordCompletion(list, row, todo, hrefs)
        }
        prune(parsed.filter { (_, todo) -> todo.isCompletionEntry })
        if (displayName != null && displayName.storedDisplayName() == null) displayName.refreshDisplayName()
    }

    /** Records the completion of [chore] from another app and reopens it, in one transaction (design D6). */
    private suspend fun recordCompletion(list: LocalTaskList, row: LocalTask, chore: VTodo, hrefs: Set<String>) {
        val interval = ChoreInterval.parse(chore.interval) ?: return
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
        val due = interval.next(at.atZone(zone()).toLocalDate())
        val current = chore.dueDate(zone())
        chore.reopen()
        chore.setDueDate(if (current != null && current.isAfter(due)) current else due, zone())
        val now = clock.millis()
        store.transaction {
            // A completion recorded like a tick: a due date moved meanwhile on the server merges to the later one.
            val reopened = row.copy(local = chore.toIcs(), state = TaskState.CHANGED, localChangeAt = now)
            if (store.replace(row, reopened.copy(dueFromTick = true)) && href !in hrefs) {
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
        !isCompletionEntry && interval != null && (status == TaskStatus.COMPLETED || completed != null)

    private companion object {
        val UTC_BASIC: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        val KEEP: Duration = Duration.ofDays(365)
        const val PRUNE_LIMIT = 200
    }
}
