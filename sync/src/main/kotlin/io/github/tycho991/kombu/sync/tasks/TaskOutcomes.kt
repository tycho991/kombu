package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.MergeResult
import io.github.tycho991.kombu.caldavclient.TaskResource
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/** The store writes that end a task's push (design D6 of task-sync); each is one compare-and-set write. */
internal class TaskOutcomes(private val session: TaskSession) {
    private val store = session.store

    /** Stores what was [sent] as the synced version; without an ETag in the answer, the server's version is read. */
    suspend fun settle(list: LocalTaskList, task: LocalTask, sent: String, etag: String?) {
        val server = if (etag == null) session.fetchOne(list, task.href) else null
        store.replace(task, synced(task).copy(base = server?.ics ?: sent, baseEtag = server?.etag ?: etag))
    }

    /** The server already holds what Kombu meant to write, for example after a lost answer. */
    suspend fun adopt(task: LocalTask, server: TaskResource) {
        store.replace(task, synced(task).copy(base = server.ics, baseEtag = server.etag))
    }

    /** Both sides changed the task in ways that collide. */
    suspend fun bothChanged(task: LocalTask, server: TaskResource) {
        conflict(task, TaskConflict.BOTH_CHANGED, server)
    }

    /** The server changed a task deleted here. */
    suspend fun changedOnServer(task: LocalTask, server: TaskResource) {
        conflict(task, TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, server)
    }

    /**
     * The server deleted a task changed here. A store link was removed by another device: that wins over what was
     * learned on it here, since no screen shows store links (design D2 of store-order).
     */
    suspend fun deletedOnServer(task: LocalTask) {
        if (isStoreLink(task.shown)) {
            store.remove(task)
        } else {
            store.replace(task, task.copy(state = TaskState.CONFLICT, conflict = TaskConflict.DELETED_ON_SERVER))
        }
    }

    /** The server moved again during a merge: the merged text stays pending on top of what it merged with. */
    suspend fun mergedPending(task: LocalTask, server: TaskResource, merged: String) {
        store.replace(task, task.copy(base = server.ics, baseEtag = server.etag, local = merged))
    }

    /** Marks the change as refused and the list as read-only (spec "Read-only lists"); returns the new list. */
    suspend fun readOnly(list: LocalTaskList, task: LocalTask): LocalTaskList {
        store.replace(task, task.copy(uploadError = TaskUploadError.READ_ONLY))
        val updated = list.copy(writable = false)
        store.replaceList(list, updated)
        return updated
    }

    private suspend fun conflict(task: LocalTask, kind: TaskConflict, server: TaskResource) {
        store.replace(
            task,
            task.copy(state = TaskState.CONFLICT, conflict = kind, server = server.ics, serverEtag = server.etag),
        )
    }

    private fun synced(task: LocalTask): LocalTask = task.copy(
        local = null,
        state = TaskState.SYNCED,
        conflict = null,
        server = null,
        serverEtag = null,
        uploadError = null,
        dueFromTick = false,
    )

    companion object {
        /** Whether two iCalendar texts hold the same task content (design D7). */
        fun same(left: String, right: String): Boolean {
            val a = VTodo.parse(left)
            val b = VTodo.parse(right)
            return a != null && b != null && a.sameContent(b)
        }

        /**
         * The text of [local] merged with [server] on top of [base], or `null` for a collision; with [laterDueWins],
         * colliding due dates merge to the later one.
         */
        fun merged(base: String?, local: String, server: String, laterDueWins: Boolean = false): String? {
            val mine = VTodo.parse(local)
            val theirs = VTodo.parse(server)
            if (mine == null || theirs == null) return null
            val result = VTodo.merge(base?.let { VTodo.parse(it) }, mine, theirs, laterDueWins)
            return (result as? MergeResult.Merged)?.task?.toIcs()
        }
    }
}

/** The store [ics] links, when it is a store link with a readable store (spec caldav-tasks "Store link entries"). */
internal fun linkedStore(ics: String?): String? = ics?.let { VTodo.parse(it) }?.takeIf { it.isStoreLink }?.storeId

/** Whether [ics] is a store link with a readable store. */
internal fun isStoreLink(ics: String?): Boolean = linkedStore(ics) != null
