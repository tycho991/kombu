package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Whether the plan calendar is still among the account's calendars (design D4 of meal-plan). */
enum class PlanState {
    /** The calendar is on the server and syncs. */
    ACTIVE,

    /** The calendar is no longer among the account's calendars; pending work waits for the user. */
    GONE,
}

/** The three meals of a day (spec meal-plan, "Week view"). */
enum class MealSlot {
    /** The first meal. */
    BREAKFAST,

    /** The meal at midday. */
    LUNCH,

    /** The evening meal. */
    DINNER,
}

/** The calendar the household plans its meals in, as stored on the device (design D4 of meal-plan). */
data class PlanCalendar(
    val localId: Long = 0,
    /** The calendar's address on the server. */
    val href: String,
    val name: String?,
    /** The color as ARGB, or `null`. */
    val color: Int?,
    /** The calendar's description, which holds the slot times. */
    val description: String?,
    val writable: Boolean,
    /** Whether the account owns the calendar and so may change the slot times. */
    val owned: Boolean,
    /** The change tag of the last complete pull, or `null` before the first one. */
    val ctag: String? = null,
    val state: PlanState = PlanState.ACTIVE,
    /** The start of the synced period at the last complete pull (epoch milliseconds), or `null` before it. */
    val syncedFrom: Long? = null,
    /** The slot times read from the [description]. */
    val slots: SlotTimes = SlotTimes.DEFAULT,
    /** The owner's display name for a calendar another account owns, or `null` when unknown (shared-list-names). */
    val ownerName: String? = null,
    /** Whether the account owns the calendar and has shared it with another account or group. */
    val sharedByMe: Boolean = false,
)

/**
 * One event of the plan calendar, as stored on the device: the last synced version [base] with its [baseEtag],
 * the pending local version [local] and, in a conflict, the [server] version. Versions are iCalendar text. It uses
 * the sync states of tasks, which mean the same for every calendar object.
 */
data class LocalMeal(
    val localId: Long = 0,
    val calendarId: Long,
    /** The event's address on the server, known from the start (`<uid>.ics` in the plan calendar). */
    val href: String,
    val base: String? = null,
    val baseEtag: String? = null,
    val local: String? = null,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val server: String? = null,
    val serverEtag: String? = null,
    val uploadError: TaskUploadError? = null,
    val localChangeAt: Long? = null,
    /** The local recipe the meal is for while that recipe has no Cookbook id yet (design D6 of meal-plan). */
    val pendingRecipeLocalId: Long? = null,
) {
    /** The version the app shows: the local one if there is one, else the synced one. */
    val shown: String? get() = local ?: base

    /** Whether the meal has work for the user or the next upload. */
    val unsynced: Boolean get() = state != TaskState.SYNCED
}

/**
 * One meal of the plan on one day, as the week view shows it, without parsing: an event, or one occurrence of a
 * recurring event.
 */
data class PlannedMeal(
    val localId: Long,
    /** The event's summary; empty when it has none. */
    val title: String,
    val servings: Int?,
    /** The Cookbook id of the meal's recipe, or `null` for a meal without recipe. */
    val recipeId: String?,
    /** The day the meal is on, in the device's time zone. */
    val date: LocalDate,
    /** The slot nearest to the meal's start, or `null` for an all-day event. */
    val slot: MealSlot?,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean,
    val recurring: Boolean,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val uploadError: TaskUploadError? = null,
    /** The local recipe the meal waits for, until it has a Cookbook id. */
    val pendingRecipeLocalId: Long? = null,
) {
    /** Whether a change of the meal waits for upload. */
    val pending: Boolean get() = state == TaskState.CREATED || state == TaskState.CHANGED
}

/**
 * The times of the three slots (design D3 of meal-plan); each slot lasts [MEAL_MINUTES]. The times are in order,
 * breakfast before lunch before dinner.
 */
data class SlotTimes(val breakfast: LocalTime, val lunch: LocalTime, val dinner: LocalTime) {
    init {
        require(breakfast < lunch && lunch < dinner) { "Slot times must be in order" }
    }

    /** The start of [slot]. */
    fun of(slot: MealSlot): LocalTime = when (slot) {
        MealSlot.BREAKFAST -> breakfast
        MealSlot.LUNCH -> lunch
        MealSlot.DINNER -> dinner
    }

    /** The slot whose start is nearest to [time]; at equal distance the earlier one (spec "Slot of an event"). */
    fun slotOf(time: LocalTime): MealSlot = MealSlot.entries.minBy { slot ->
        kotlin.math.abs(of(slot).toSecondOfDay() - time.toSecondOfDay())
    }

    /** The times and their meals. */
    companion object {
        /** How long a planned meal lasts, in minutes. */
        const val MEAL_MINUTES: Long = 30

        /** 08:00, 12:30 and 18:30, the times of a plan calendar that states none. */
        val DEFAULT: SlotTimes = SlotTimes(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(18, 30))
    }
}
