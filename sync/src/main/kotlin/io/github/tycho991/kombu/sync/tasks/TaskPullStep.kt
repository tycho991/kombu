package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.TaskResource
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.orAbort
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Downloads server changes of the chosen lists (design D5 of task-sync, step 2). A list whose change tag did not
 * move is skipped. Tasks with pending local changes are left to the push, except where the server deleted them.
 * The new change tag is stored only after all fetches of the list succeeded, so an interrupted pull is redone.
 */
internal class TaskPullStep(private val session: TaskSession) {
    private val client = session.client
    private val store = session.store
    private val credentials = session.credentials

    suspend fun run() {
        val remote = client.taskLists(credentials).orAbort().associateBy { it.href.key() }
        store.lists().forEach { list ->
            val server = remote[list.href]
            if (server == null) gone(list) else pull(list, server)
        }
    }

    /** The list is no longer among the account's task lists (spec "Lists gone from the account"). */
    private suspend fun gone(list: LocalTaskList) {
        if (list.state != TaskListState.GONE) store.replaceList(list, list.copy(state = TaskListState.GONE))
        store.tasks(list.localId)
            .filter { it.state == TaskState.SYNCED || it.state == TaskState.DELETED }
            .forEach { store.remove(it) }
    }

    private suspend fun pull(list: LocalTaskList, server: TaskList) {
        val refreshed = list.copy(
            name = server.name,
            color = server.color,
            writable = server.writable,
            state = TaskListState.ACTIVE,
            owned = server.owned,
            ownerName = server.ownerName,
            sharedByMe = server.sharedByMe,
        )
        val current = refreshed.takeIf { it == list || store.replaceList(list, it) } ?: return
        if (server.ctag != null && server.ctag == current.ctag) return
        val entries = client.taskEntries(credentials, server).orAbort().associate { it.href.key() to it.etag }
        val rows = store.tasks(current.localId).associateBy { it.href }
        rows.values.filter { it.href !in entries }.forEach { missing(it) }
        val wanted = entries.filter { (href, etag) -> needsFetch(rows[href], etag) }.keys
        if (wanted.isNotEmpty()) {
            client.fetchTasks(credentials, server, wanted.map { it.toHttpUrl() }).orAbort()
                .forEach { fetched(current, rows[it.href.key()], it) }
        }
        store.replaceList(current, current.copy(ctag = server.ctag))
    }

    private fun needsFetch(row: LocalTask?, etag: String): Boolean = when (row?.state) {
        null -> true
        TaskState.SYNCED -> row.baseEtag != etag
        TaskState.CONFLICT -> row.serverEtag != etag
        else -> false
    }

    /** The server no longer has [row] (spec "Server deletions"). */
    private suspend fun missing(row: LocalTask) {
        when (row.state) {
            TaskState.SYNCED, TaskState.DELETED -> store.remove(row)

            // A store link removed elsewhere wins over what was learned on it here (design D2 of store-order).
            TaskState.CHANGED ->
                if (isStoreLink(row.shown)) {
                    store.remove(row)
                } else {
                    store.replace(row, row.copy(state = TaskState.CONFLICT, conflict = TaskConflict.DELETED_ON_SERVER))
                }

            TaskState.CONFLICT ->
                if (row.server != null) store.replace(row, row.copy(server = null, serverEtag = null))

            TaskState.CREATED -> Unit
        }
    }

    private suspend fun fetched(list: LocalTaskList, row: LocalTask?, resource: TaskResource) {
        when (row?.state) {
            null -> store.insert(
                LocalTask(
                    listId = list.localId,
                    href = resource.href.key(),
                    base = resource.ics,
                    baseEtag = resource.etag,
                    state = TaskState.SYNCED,
                ),
            )

            TaskState.SYNCED -> store.replace(row, row.copy(base = resource.ics, baseEtag = resource.etag))

            TaskState.CONFLICT -> store.replace(row, row.copy(server = resource.ics, serverEtag = resource.etag))

            else -> Unit
        }
    }
}
