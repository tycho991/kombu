package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.data.recipes.SyncProblem

/**
 * The local task lists as the task sync engine needs them (design D1, D5 of task-sync); [RoomTaskStore]
 * implements it, and tests use an in-memory one. Writes are compare-and-set: they apply only if the stored row
 * still equals what the engine read, so an edit the user made meanwhile is never overwritten.
 */
interface LocalTaskStore {
    /** Every chosen list. */
    suspend fun lists(): List<LocalTaskList>

    /** Replaces [expected] by [updated] if the stored list still equals [expected]. */
    suspend fun replaceList(expected: LocalTaskList, updated: LocalTaskList): Boolean

    /** Every task of the list [listId], deleted and unreadable ones included. */
    suspend fun tasks(listId: Long): List<LocalTask>

    /** Tasks waiting for upload, oldest change first. */
    suspend fun pending(): List<LocalTask>

    /** Stores a new task, or returns `null` if its list no longer exists or a task has its address. */
    suspend fun insert(task: LocalTask): LocalTask?

    /** Replaces [expected] by [updated] if the stored task still equals [expected]. */
    suspend fun replace(expected: LocalTask, updated: LocalTask): Boolean

    /** Removes [expected] if the stored task still equals it. */
    suspend fun remove(expected: LocalTask): Boolean

    /** The counter of local changes, to notice changes made during a run. */
    suspend fun localChangeSeq(): Long

    /** Records a successful task sync at [at] (epoch milliseconds) and clears the problem. */
    suspend fun recordSuccess(at: Long)

    /** Records why the last task sync failed. */
    suspend fun recordProblem(problem: SyncProblem)

    /**
     * Runs [block] as one transaction where the store supports it: its writes are stored together, or, if it throws,
     * none of them.
     */
    suspend fun <T> transaction(block: suspend () -> T): T = block()
}

/** The account-wide flag that the server rejected the credentials, shared by the recipe and the task sync. */
interface CredentialsState {
    /** Whether the stored credentials were rejected and no sync may run until the user signs in again. */
    suspend fun credentialsRejected(): Boolean

    /** Records that the server rejected the stored credentials. */
    suspend fun rejectCredentials()
}
