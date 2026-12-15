package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.Expected
import io.github.tycho991.kombu.caldavclient.TaskResource
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.WriteResult
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.sync.orAbort
import io.github.tycho991.kombu.sync.tasks.TaskOutcomes.Companion.merged
import io.github.tycho991.kombu.sync.tasks.TaskOutcomes.Companion.same
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Uploads pending local changes of writable, active lists, oldest first (design D6 of task-sync). Every write is
 * guarded by the ETag Kombu last synced; a server version that moved meanwhile is merged per property (design D7)
 * or becomes a conflict, never an overwrite. Each method returns whether the list turned out read-only.
 */
internal class TaskPushStep(private val session: TaskSession) {
    private val client = session.client
    private val store = session.store
    private val credentials = session.credentials
    private val outcomes = TaskOutcomes(session)

    suspend fun run() {
        val lists = store.lists().associateBy { it.localId }.toMutableMap()
        store.pending().forEach { task ->
            val list = lists[task.listId]?.takeIf { it.state == TaskListState.ACTIVE }
            when {
                list == null -> Unit

                // The pull found the list read-only: the change stays pending, marked, and is not sent.
                !list.writable -> if (task.uploadError == null) {
                    store.replace(task, task.copy(uploadError = TaskUploadError.READ_ONLY))
                }

                push(list, task) -> lists[list.localId] = outcomes.readOnly(list, task)
            }
        }
    }

    private suspend fun push(list: LocalTaskList, task: LocalTask): Boolean = when (task.state) {
        TaskState.CREATED -> create(list, task)
        TaskState.CHANGED -> change(list, task)
        TaskState.DELETED -> delete(list, task)
        TaskState.SYNCED, TaskState.CONFLICT -> false
    }

    private suspend fun create(list: LocalTaskList, task: LocalTask): Boolean {
        val sent = checkNotNull(task.local)
        return when (val result = put(task, sent, Expected.New)) {
            is WriteResult.Written -> outcomes.settle(list, task, sent, result.etag).let { false }

            WriteResult.Conflict -> {
                session.fetchOne(list, task.href)?.let { server ->
                    // A completion entry at a taken address was recorded by another device first, from the same
                    // completion in another app (design D6 of household-chores): it is done, and the server's
                    // entry replaces the local one. A store link is on no screen and takes the server's version
                    // (design D2 of store-order).
                    if (same(server.ics, sent) || isCompletionEntry(sent) || isStoreLink(sent)) {
                        outcomes.adopt(task, server)
                    } else {
                        outcomes.bothChanged(task, server)
                    }
                }
                false
            }

            WriteResult.Gone -> false

            WriteResult.ReadOnly -> true
        }
    }

    private suspend fun change(list: LocalTaskList, task: LocalTask): Boolean {
        val sent = checkNotNull(task.local)
        val etag = task.baseEtag ?: return create(list, task)
        return when (val result = put(task, sent, Expected.Version(etag))) {
            is WriteResult.Written -> outcomes.settle(list, task, sent, result.etag).let { false }
            WriteResult.Conflict -> merge(list, task, sent)
            WriteResult.Gone -> outcomes.deletedOnServer(task).let { false }
            WriteResult.ReadOnly -> true
        }
    }

    /**
     * The server moved since the last sync: merge with its version, or keep both as a conflict (design D7). After a
     * tick, a due date changed on both sides merges to the later one (design D7 of household-chores).
     */
    private suspend fun merge(list: LocalTaskList, task: LocalTask, sent: String): Boolean {
        val server = session.fetchOne(list, task.href)
        val ics = server?.let { merged(task.base, sent, it.ics, laterDueWins = task.dueFromTick) }
        when {
            server == null -> outcomes.deletedOnServer(task)

            same(server.ics, sent) -> outcomes.adopt(task, server)

            // A link another app made something else, such as a link of another store, is kept as that, without
            // what was learned here (design D2 of store-order).
            isStoreLink(sent) && linkedStore(server.ics) != linkedStore(sent) -> outcomes.adopt(task, server)

            // No screen shows store links: a link that does not merge keeps the server's version, whatever another
            // app made of it (design D2 of store-order).
            ics == null && isStoreLink(sent) -> outcomes.adopt(task, server)

            ics == null -> outcomes.bothChanged(task, server)

            else -> return putMerged(list, task, server, ics)
        }
        return false
    }

    private suspend fun putMerged(list: LocalTaskList, task: LocalTask, server: TaskResource, ics: String): Boolean =
        when (val result = put(task, ics, Expected.Version(server.etag))) {
            is WriteResult.Written -> outcomes.settle(list, task, ics, result.etag).let { false }
            WriteResult.Conflict -> outcomes.mergedPending(task, server, ics).let { false }
            WriteResult.Gone -> outcomes.deletedOnServer(task).let { false }
            WriteResult.ReadOnly -> true
        }

    private suspend fun delete(list: LocalTaskList, task: LocalTask): Boolean {
        val etag = task.baseEtag ?: return store.remove(task).let { false }
        return when (deleteOnServer(task, etag)) {
            is WriteResult.Written, WriteResult.Gone -> store.remove(task).let { false }
            WriteResult.Conflict -> deleteMoved(list, task)
            WriteResult.ReadOnly -> true
        }
    }

    /** The server moved since the last sync of a task deleted here: delete its version, adopt it, or ask. */
    private suspend fun deleteMoved(list: LocalTaskList, task: LocalTask): Boolean {
        val server = session.fetchOne(list, task.href)
        return when {
            server == null -> store.remove(task).let { false }

            // Only the ETag moved, for example because the server rewrote the text: delete that version.
            task.base?.let { same(server.ics, it) } == true -> deleteVersion(task, server)

            // No screen shows completion entries, so their conflicts could not be decided: removing one, by an
            // undo or by pruning, gives way to a change on the server, which keeps both people's data.
            isCompletionEntry(server.ics) -> outcomes.adopt(task, server).let { false }

            // Removing a store link wins over what another device learned on it; a link another app turned into
            // something else, such as a link of another store, is kept as that (design D2 of store-order).
            isStoreLink(task.base) ->
                if (linkedStore(server.ics) == linkedStore(task.base)) {
                    deleteVersion(task, server)
                } else {
                    outcomes.adopt(task, server).let { false }
                }

            else -> outcomes.changedOnServer(task, server).let { false }
        }
    }

    /**
     * Deletes the server's current version of a task deleted here; if it moved again, the next run tries. Returns
     * whether the list turned out read-only, which keeps the deletion pending.
     */
    private suspend fun deleteVersion(task: LocalTask, server: TaskResource): Boolean =
        when (deleteOnServer(task, server.etag)) {
            is WriteResult.Written, WriteResult.Gone -> store.remove(task).let { false }
            WriteResult.Conflict -> false
            WriteResult.ReadOnly -> true
        }

    private suspend fun put(task: LocalTask, ics: String, expected: Expected): WriteResult =
        client.putTask(credentials, task.href.toHttpUrl(), ics, expected).orAbort()

    private suspend fun deleteOnServer(task: LocalTask, etag: String): WriteResult =
        client.deleteTask(credentials, task.href.toHttpUrl(), etag).orAbort()
}

/** Whether [ics] is the entry of a completion (design D4 of household-chores). */
private fun isCompletionEntry(ics: String): Boolean = VTodo.parse(ics)?.isCompletionEntry == true
