package io.github.tycho991.kombu.data.tasks.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.tycho991.kombu.data.recipes.db.ProblemKind
import io.github.tycho991.kombu.data.tasks.TaskConflict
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

/** Counts of one list's tasks for the status (design D10). */
internal data class ListCounts(val listId: Long, val open: Int, val pending: Int, val conflicts: Int, val refused: Int)
