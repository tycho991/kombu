package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskSyncStatusEntity
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import io.github.tycho991.kombu.data.tasks.db.withProblem

/** [LocalTaskStore] on top of the Room database. */
// Each function implements one function of LocalTaskStore; the interface defines the count.
@Suppress("TooManyFunctions")
class RoomTaskStore(private val database: KombuDatabase) : LocalTaskStore {
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()
    private val status = database.taskSyncStatusDao()

    override suspend fun lists(): List<LocalTaskList> = lists.all().map { it.toModel() }

    override suspend fun replaceList(expected: LocalTaskList, updated: LocalTaskList): Boolean =
        database.withTransaction {
            val matches = lists.byLocalId(expected.localId)?.toModel() == expected
            if (matches) lists.update(updated.copy(localId = expected.localId).toEntity())
            matches
        }

    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }

    override suspend fun tasks(listId: Long): List<LocalTask> = tasks.forList(listId).map { it.toModel() }

    override suspend fun pending(): List<LocalTask> = tasks.pending().map { it.toModel() }

    override suspend fun insert(task: LocalTask): LocalTask? = database.withTransaction {
        if (lists.byLocalId(task.listId) == null || tasks.byHref(task.href) != null) {
            null
        } else {
            task.copy(localId = tasks.insert(task.copy(localId = 0).toEntity()))
        }
    }

    override suspend fun replace(expected: LocalTask, updated: LocalTask): Boolean = database.withTransaction {
        val matches = tasks.byLocalId(expected.localId)?.toModel() == expected
        if (matches) tasks.update(updated.copy(localId = expected.localId).toEntity())
        matches
    }

    override suspend fun remove(expected: LocalTask): Boolean = database.withTransaction {
        val matches = tasks.byLocalId(expected.localId)?.toModel() == expected
        if (matches) tasks.delete(expected.localId)
        matches
    }

    override suspend fun localChangeSeq(): Long = status.get()?.localChangeSeq ?: 0

    override suspend fun recordSuccess(at: Long) {
        updateStatus { it.copy(lastSuccessAt = at, problem = null, problemDetail = null) }
    }

    override suspend fun recordProblem(problem: SyncProblem) {
        updateStatus { it.withProblem(problem) }
    }

    private suspend fun updateStatus(change: (TaskSyncStatusEntity) -> TaskSyncStatusEntity) {
        database.withTransaction { status.put(change(status.get() ?: TaskSyncStatusEntity())) }
    }
}
