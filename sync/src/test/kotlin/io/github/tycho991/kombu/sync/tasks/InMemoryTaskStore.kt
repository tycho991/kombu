package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.LocalTaskStore
import io.github.tycho991.kombu.data.tasks.TaskState

/** A [LocalTaskStore] in memory with the compare-and-set semantics of the Room store. */
class InMemoryTaskStore : LocalTaskStore {
    private val lists = linkedMapOf<Long, LocalTaskList>()
    private val rows = linkedMapOf<Long, LocalTask>()
    private var nextId = 1L
    private var seq = 0L
    var lastSuccessAt: Long? = null
    var problem: SyncProblem? = null

    /** Called once at the start of the next [pending], to make a change while a run is going on. */
    var duringPush: (suspend () -> Unit)? = null

    val all: List<LocalTask> get() = rows.values.toList()

    fun addList(list: LocalTaskList): LocalTaskList = list.copy(localId = nextId++).also { lists[it.localId] = it }

    fun list(localId: Long): LocalTaskList? = lists[localId]

    fun add(task: LocalTask): LocalTask = task.copy(localId = nextId++).also { rows[it.localId] = it }

    fun task(summary: String): LocalTask? =
        rows.values.firstOrNull { row -> row.shown?.let { VTodo.parse(it)?.summary } == summary }

    fun byHref(href: String): LocalTask? = rows.values.firstOrNull { it.href == href }

    /** An edit by the user, as `TaskRepository` makes it. */
    fun edit(task: LocalTask, edited: LocalTask) {
        rows[task.localId] = edited
        seq++
    }

    override suspend fun lists(): List<LocalTaskList> = lists.values.toList()

    override suspend fun replaceList(expected: LocalTaskList, updated: LocalTaskList): Boolean {
        val matches = lists[expected.localId] == expected
        if (matches) lists[expected.localId] = updated.copy(localId = expected.localId)
        return matches
    }

    override suspend fun tasks(listId: Long): List<LocalTask> = rows.values.filter { it.listId == listId }

    override suspend fun pending(): List<LocalTask> {
        duringPush?.let { change ->
            duringPush = null
            change()
        }
        return rows.values
            .filter { it.state in setOf(TaskState.CREATED, TaskState.CHANGED, TaskState.DELETED) }
            .sortedBy { it.localChangeAt ?: 0 }
    }

    override suspend fun insert(task: LocalTask): LocalTask? =
        if (task.listId !in lists || rows.values.any { it.href == task.href }) null else add(task)

    override suspend fun replace(expected: LocalTask, updated: LocalTask): Boolean {
        val matches = rows[expected.localId] == expected
        if (matches) rows[expected.localId] = updated.copy(localId = expected.localId)
        return matches
    }

    override suspend fun remove(expected: LocalTask): Boolean {
        val matches = rows[expected.localId] == expected
        if (matches) rows.remove(expected.localId)
        return matches
    }

    override suspend fun localChangeSeq(): Long = seq

    override suspend fun recordSuccess(at: Long) {
        lastSuccessAt = at
        problem = null
    }

    override suspend fun recordProblem(problem: SyncProblem) {
        this.problem = problem
    }
}

/** The account-wide credentials flag in memory. */
class InMemoryCredentialsState : CredentialsState {
    var rejected = false

    override suspend fun credentialsRejected(): Boolean = rejected

    override suspend fun rejectCredentials() {
        rejected = true
    }
}
