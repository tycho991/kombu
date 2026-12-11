package io.github.tycho991.kombu.data.meals.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.recipes.db.ProblemKind
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/** The row of the `plan_calendar` table: the one plan calendar (design D4 of meal-plan). */
@Entity(tableName = "plan_calendar", indices = [Index(value = ["href"], unique = true)])
internal data class PlanCalendarEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val href: String,
    val name: String?,
    val color: Int?,
    val description: String?,
    val writable: Boolean,
    val owned: Boolean,
    val ctag: String?,
    val state: PlanState,
    val syncedFrom: Long?,
    /** The slot times as minutes of the day. */
    val breakfast: Int,
    val lunch: Int,
    val dinner: Int,
    /** The owner's display name for a calendar another account owns, or `null` (design D4 of shared-list-names). */
    val ownerName: String? = null,
    /** Whether the account owns the calendar and has shared it with another account or group. */
    @ColumnInfo(defaultValue = "0") val sharedByMe: Boolean = false,
)

/** Row of the `meals` table; the iCalendar columns hold the text exactly as it is sent and received. */
@Entity(
    tableName = "meals",
    foreignKeys = [
        ForeignKey(
            entity = PlanCalendarEntity::class,
            parentColumns = ["localId"],
            childColumns = ["calendarId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["href"], unique = true),
        Index(value = ["calendarId"]),
        Index(value = ["state"]),
        Index(value = ["startAt"]),
    ],
)
internal data class MealEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val calendarId: Long,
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
    val pendingRecipeLocalId: Long?,
    /** The shown version's `UID`. */
    val uid: String?,
    /** The shown summary; empty when the event has none. */
    val title: String,
    /**
     * The shown start (epoch milliseconds): the instant for a timed event, midnight UTC of its first day for an
     * all-day event, so that the day does not depend on the time zone.
     */
    val startAt: Long?,
    /** The shown end, in the same form as [startAt]. */
    val endAt: Long?,
    val allDay: Boolean,
    val recurring: Boolean,
    /** The text of `X-KOMBU-RECIPE`; a recipe known only from the `URL` is found through [url]. */
    val recipeId: String?,
    val url: String?,
    val servings: Int?,
    /** Whether the shown version is a readable event; unreadable objects are kept but never shown or written. */
    val readable: Boolean,
)

/** The single row of the `meal_sync_status` table. */
@Entity(tableName = "meal_sync_status")
internal data class MealSyncStatusEntity(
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

/** Counts of the plan's meals for the status. */
internal data class MealCounts(val pending: Int, val conflicts: Int, val refused: Int)
