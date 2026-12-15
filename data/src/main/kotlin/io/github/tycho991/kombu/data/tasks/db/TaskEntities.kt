package io.github.tycho991.kombu.data.tasks.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.tycho991.kombu.data.recipes.db.ProblemKind
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskKind
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/** Row of the `task_lists` table: one chosen list (design D2 of task-sync). */
@Entity(tableName = "task_lists", indices = [Index(value = ["href"], unique = true)])
internal data class TaskListEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val href: String,
    val name: String?,
    val color: Int?,
    val writable: Boolean,
    val ctag: String?,
    val state: TaskListState,
    /** What the list is used for; lists chosen before version 7 are shopping lists (design D1 of household-chores). */
    @ColumnInfo(defaultValue = "SHOPPING") val purpose: TaskListPurpose = TaskListPurpose.SHOPPING,
    /** Whether the account owns the list; refreshed on every sync (design D4 of shared-list-names). */
    @ColumnInfo(defaultValue = "1") val owned: Boolean = true,
    /** The owner's display name for a list another account owns, or `null`. */
    val ownerName: String? = null,
    /** Whether the account owns the list and has shared it with another account or group. */
    @ColumnInfo(defaultValue = "0") val sharedByMe: Boolean = false,
)

/**
 * Row of the `tasks` table; the iCalendar columns hold the text exactly as it is sent and received. The
 * [PurchaseTriggers] on this table record tick-offs; a migration that recreates the table must create them again.
 */
@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["localId"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["href"], unique = true), Index(value = ["listId"]), Index(value = ["state"])],
)
internal data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val listId: Long,
    val href: String,
    val baseIcs: String?,
    val baseEtag: String?,
    val localIcs: String?,
    val state: TaskState,
    val conflict: TaskConflict?,
    val serverIcs: String?,
    val serverEtag: String?,
    val uploadError: TaskUploadError?,
    val localChangeAt: Long?,
    /** The shown version's `UID`, extracted for later lookups. */
    val uid: String?,
    /** The shown summary, extracted for lists and sorting; empty when the task has none. */
    val summary: String,
    /** The shown categories, newline-separated. */
    val categories: String,
    val completed: Boolean,
    val completedAt: Long?,
    /** Whether the shown version is a readable task; unreadable objects are kept but never shown or written. */
    val readable: Boolean,
    /** The shown quantity, the raw text of `X-KOMBU-QUANTITY` (design D3 of shopping-quantities). */
    val quantity: String? = null,
    // The chore columns of design D10 of household-chores, extracted from the shown version like the ones above.
    /** What the task is: a chore, a completion entry or a one-off task; `null` for rows written before version 7. */
    val kind: TaskKind? = null,
    /** The shown due date as an epoch day, read in the device's time zone. */
    val dueDay: Long? = null,
    /** The shown raw text of `X-KOMBU-INTERVAL`. */
    val choreInterval: String? = null,
    /** The shown raw text of `X-KOMBU-MONTHS` (design D5 of fixed-month-and-anytime-chores). */
    val choreMonths: String? = null,
    /** Whether the shown version has `X-KOMBU-ANYTIME` (design D5 of fixed-month-and-anytime-chores). */
    @ColumnInfo(defaultValue = "0") val choreAnytime: Boolean = false,
    /** The shown raw text of `X-KOMBU-EFFORT`. */
    val effort: String? = null,
    /** The unique id of the task a completion entry belongs to: its sibling relation, else its first relation. */
    val relatedUid: String? = null,
    /** The login name of a completion entry's person. */
    val doneBy: String? = null,
    /** The display name of a completion entry's person. */
    val doneByName: String? = null,
    // The store columns of design D2 of store-detection, extracted from the shown version like the ones above.
    /** The shown store identity, the text of a readable `X-KOMBU-STORE`, such as `way/456`. */
    val storeId: String? = null,
    /** The shown radius of a store link in meters, `X-KOMBU-STORE-RADIUS`. */
    val storeRadius: Int? = null,
    /** The shown `LOCATION` of a task with a store: the store's name and address. */
    val storeName: String? = null,
    /** The shown latitude of `GEO` of a task with a store. */
    val storeLat: Double? = null,
    /** The shown longitude of `GEO` of a task with a store. */
    val storeLon: Double? = null,
    /** See [io.github.tycho991.kombu.data.tasks.LocalTask.dueFromTick]. */
    @ColumnInfo(defaultValue = "0") val dueFromTick: Boolean = false,
)

/** The single row of the `task_sync_status` table. */
@Entity(tableName = "task_sync_status")
internal data class TaskSyncStatusEntity(
    @PrimaryKey val id: Int = SINGLE_ROW,
    val lastSuccessAt: Long? = null,
    val problem: ProblemKind? = null,
    val problemDetail: String? = null,
    val localChangeSeq: Long = 0,
) {
    companion object {
        const val SINGLE_ROW = 0
    }
}

/** The newest completion time, in epoch milliseconds, of the task with the unique id [uid]. */
internal data class LastDone(val uid: String, val completedAt: Long)

/** Counts of one list's tasks for the status (design D10). */
internal data class ListCounts(val listId: Long, val open: Int, val pending: Int, val conflicts: Int, val refused: Int)
