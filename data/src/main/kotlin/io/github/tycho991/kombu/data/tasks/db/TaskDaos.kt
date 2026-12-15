package io.github.tycho991.kombu.data.tasks.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import kotlinx.coroutines.flow.Flow

/** Queries on the `task_lists` table. */
@Dao
internal interface TaskListDao {
    @Insert
    suspend fun insert(list: TaskListEntity): Long

    @Update
    suspend fun update(list: TaskListEntity)

    @Query("DELETE FROM task_lists WHERE localId = :localId")
    suspend fun delete(localId: Long)

    @Query("DELETE FROM task_lists")
    suspend fun deleteAll()

    @Query("SELECT * FROM task_lists WHERE localId = :localId")
    suspend fun byLocalId(localId: Long): TaskListEntity?

    @Query("SELECT * FROM task_lists WHERE href = :href")
    suspend fun byHref(href: String): TaskListEntity?

    /** Marks the own list at [href] as shared by the account (design D3 of list-sharing). */
    @Query("UPDATE task_lists SET sharedByMe = 1 WHERE href = :href AND owned = 1")
    suspend fun markSharedByMe(href: String)

    @Query("SELECT * FROM task_lists ORDER BY name COLLATE NOCASE, localId")
    suspend fun all(): List<TaskListEntity>

    @Query("SELECT * FROM task_lists ORDER BY name COLLATE NOCASE, localId")
    fun observeAll(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists WHERE purpose = :purpose ORDER BY name COLLATE NOCASE, localId")
    fun observeWithPurpose(purpose: TaskListPurpose): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists WHERE purpose = :purpose ORDER BY localId")
    suspend fun withPurpose(purpose: TaskListPurpose): List<TaskListEntity>
}

/** Queries on the `tasks` table. */
@Dao
internal interface TaskDao {
    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE localId = :localId")
    suspend fun delete(localId: Long)

    @Query("DELETE FROM tasks WHERE listId = :listId")
    suspend fun deleteForList(listId: Long)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()

    @Query("SELECT * FROM tasks WHERE localId = :localId")
    suspend fun byLocalId(localId: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE href = :href")
    suspend fun byHref(href: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE listId = :listId ORDER BY localId")
    suspend fun forList(listId: Long): List<TaskEntity>

    /** Changes waiting for upload, oldest first (design D5). */
    @Query("SELECT * FROM tasks WHERE state IN ('CREATED', 'CHANGED', 'DELETED') ORDER BY localChangeAt, localId")
    suspend fun pending(): List<TaskEntity>
}

/** Read-only queries on the store links in the `tasks` table (design D2 of store-detection). */
@Dao
internal interface StoreLinkDao {
    /**
     * The store links of every shopping list that are not deleted here and have a position (design D2 of
     * store-detection), newest link first.
     */
    @Query(
        "SELECT * FROM tasks WHERE state != 'DELETED' AND readable = 1 AND kind = 'STORE' AND storeId IS NOT NULL " +
            "AND storeLat IS NOT NULL AND storeLon IS NOT NULL " +
            "AND listId IN (SELECT localId FROM task_lists WHERE purpose = 'SHOPPING') " +
            "ORDER BY completedAt DESC, localId DESC",
    )
    fun storeLinks(): Flow<List<TaskEntity>>

    /** The store links of the store [storeId] in the list [listId] that are not deleted here. */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND storeId = :storeId AND kind = 'STORE' AND state != 'DELETED'",
    )
    suspend fun storeLinksOf(listId: Long, storeId: String): List<TaskEntity>
}

/** Read-only queries on the `tasks` table for the app's screens and counts. */
@Dao
internal interface TaskViewDao {
    /**
     * The tasks the app shows for a list: readable ones that are not deleted here, open ones first; store links are
     * no tasks to show (design D2 of store-detection).
     */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND state != 'DELETED' AND readable = 1 " +
            "AND (kind IS NULL OR kind != 'STORE') ORDER BY completed, summary COLLATE NOCASE, localId",
    )
    fun visible(listId: Long): Flow<List<TaskEntity>>

    /** The tasks the app shows, as [visible] gives them, for every shopping list (design D1 of household-chores). */
    @Query(
        "SELECT * FROM tasks WHERE state != 'DELETED' AND readable = 1 AND (kind IS NULL OR kind != 'STORE') " +
            "AND listId IN (SELECT localId FROM task_lists WHERE purpose = 'SHOPPING') " +
            "ORDER BY listId, completed, summary COLLATE NOCASE, localId",
    )
    fun visibleInAll(): Flow<List<TaskEntity>>

    @Query(
        "SELECT listId, " +
            "SUM(CASE WHEN state != 'DELETED' AND readable = 1 AND completed = 0 THEN 1 ELSE 0 END) AS open, " +
            // A tick changes its chore and adds a completion entry: it counts once, by its chore. The tick of an
            // anytime chore leaves the chore alone and counts by its entry.
            "SUM(CASE WHEN state IN ('CREATED', 'CHANGED', 'DELETED') AND (kind IS NULL OR kind != 'DONE' " +
            "OR NOT EXISTS (SELECT 1 FROM tasks c WHERE c.listId = t.listId AND c.uid = t.relatedUid " +
            "AND c.state IN ('CREATED', 'CHANGED', 'DELETED'))) THEN 1 ELSE 0 END) AS pending, " +
            "SUM(CASE WHEN state = 'CONFLICT' THEN 1 ELSE 0 END) AS conflicts, " +
            "SUM(CASE WHEN uploadError IS NOT NULL AND state != 'CONFLICT' THEN 1 ELSE 0 END) AS refused " +
            "FROM tasks t GROUP BY listId",
    )
    fun counts(): Flow<List<ListCounts>>

    /** The chores and one-off tasks of the chore list [listId] the app shows (design D10 of household-chores). */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND state != 'DELETED' AND readable = 1 " +
            "AND (kind IS NULL OR kind != 'DONE') ORDER BY summary COLLATE NOCASE, localId",
    )
    fun choresOf(listId: Long): Flow<List<TaskEntity>>

    /**
     * The newest completion time of each task of the chore list [listId] with completion entries, by its unique id
     * (design D5 of fixed-month-and-anytime-chores).
     */
    @Query(
        "SELECT relatedUid AS uid, MAX(completedAt) AS completedAt FROM tasks WHERE listId = :listId " +
            "AND state != 'DELETED' AND readable = 1 AND kind = 'DONE' AND relatedUid IS NOT NULL " +
            "AND completedAt IS NOT NULL GROUP BY relatedUid",
    )
    fun lastDoneOf(listId: Long): Flow<List<LastDone>>

    /**
     * The chore or one-off task of the chore list [listId] with the unique id [uid], if it is readable and not
     * deleted (design D3 of chores-by-tag).
     */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND uid = :uid AND state != 'DELETED' AND readable = 1 " +
            "AND (kind IS NULL OR kind != 'DONE') ORDER BY localId LIMIT 1",
    )
    suspend fun choreByUid(listId: Long, uid: String): TaskEntity?

    /** The newest completion entry of the chore with the unique id [uid] in the chore list [listId], if any. */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND relatedUid = :uid AND kind = 'DONE' AND state != 'DELETED' " +
            "AND readable = 1 AND completedAt IS NOT NULL ORDER BY completedAt DESC, localId DESC LIMIT 1",
    )
    suspend fun newestCompletionOf(listId: Long, uid: String): TaskEntity?

    /** The completion entries of the chore list [listId], oldest first. */
    @Query(
        "SELECT * FROM tasks WHERE listId = :listId AND state != 'DELETED' AND readable = 1 AND kind = 'DONE' " +
            "ORDER BY completedAt, localId",
    )
    fun completionsOf(listId: Long): Flow<List<TaskEntity>>

    @Query("SELECT COUNT(*) FROM tasks WHERE state != 'SYNCED'")
    suspend fun countUnsynced(): Int

    @Query("SELECT COUNT(*) FROM tasks WHERE listId = :listId AND state != 'SYNCED'")
    suspend fun countUnsynced(listId: Long): Int
}

/** Advances the task change counter, creating the status row if needed; call it inside the change's transaction. */
internal suspend fun TaskSyncStatusDao.bumpLocalChangeSeq() {
    if (incrementLocalChangeSeq() == 0) put(TaskSyncStatusEntity(localChangeSeq = 1))
}

/** Queries on the single-row `task_sync_status` table. */
@Dao
internal interface TaskSyncStatusDao {
    @Query("SELECT * FROM task_sync_status WHERE id = 0")
    suspend fun get(): TaskSyncStatusEntity?

    @Query("SELECT * FROM task_sync_status WHERE id = 0")
    fun observe(): Flow<TaskSyncStatusEntity?>

    @Upsert
    suspend fun put(status: TaskSyncStatusEntity)

    @Query("UPDATE task_sync_status SET localChangeSeq = localChangeSeq + 1 WHERE id = 0")
    suspend fun incrementLocalChangeSeq(): Int

    @Query("DELETE FROM task_sync_status")
    suspend fun deleteAll()
}
