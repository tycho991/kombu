package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.RoomProgress
import io.github.tycho991.kombu.chores.Urgency
import java.time.Instant
import java.time.LocalDate

/**
 * One chore or one-off task of the chore list as the household area shows it (spec household-chores "Chores in the
 * task list"), from the extracted columns.
 */
data class Chore(
    val localId: Long,
    val listId: Long,
    /** The chore's name; empty when the task has no summary. */
    val name: String,
    /** The room, the first category; `null` for a task without a room. */
    val room: String?,
    /** How the chore is planned; `null` for a one-off task. */
    val schedule: ChoreSchedule?,
    val effort: Effort,
    /** The next due date; `null` without one. */
    val due: LocalDate?,
    /** The urgency on the day the chores were read; `null` for a one-off task and an anytime chore. */
    val urgency: Urgency?,
    /** Whether a one-off task is completed; a chore stays open. */
    val completed: Boolean,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val uploadError: TaskUploadError? = null,
    /**
     * The day of the chore's newest completion entry in the device's time zone, `null` when it has none (spec
     * household-chores "Last done of an anytime chore").
     */
    val lastDone: LocalDate? = null,
    /** The unique id of the task, the same for every member of a shared list (design D1 of chores-by-tag). */
    val uid: String = "",
) {
    /** Whether this is a one-off task, without a schedule. */
    val oneOff: Boolean get() = schedule == null

    /** Whether this is an anytime chore, without due date and urgency. */
    val anytime: Boolean get() = schedule == ChoreSchedule.Anytime
}

/**
 * One room of the chore list with its chores with an urgency, the most urgent first, then its anytime chores by
 * name, then its one-off tasks.
 */
data class ChoreRoom(
    /** The room's name; `null` for the tasks without a room. */
    val name: String?,
    val chores: List<Chore>,
    val progress: RoomProgress,
)

/** The values of a chore as the chore sheet edits them (spec household-chores "Adding a chore"). */
data class ChoreValues(
    val name: String,
    val room: String?,
    val schedule: ChoreSchedule,
    val effort: Effort,
    /**
     * The next due date; `null` gives the date of [defaultDue]. An anytime chore has none, whatever is set here.
     */
    val due: LocalDate?,
) {
    /** The values of a chore every [interval]. */
    constructor(name: String, room: String?, interval: ChoreInterval, effort: Effort, due: LocalDate?) :
        this(name, room, ChoreSchedule.Every(interval), effort, due)
}

/** The schedule of this task, `null` for a one-off task (design D1 of fixed-month-and-anytime-chores). */
fun VTodo.choreSchedule(): ChoreSchedule? = ChoreSchedule.read(interval, months, isAnytime)

/**
 * When a chore planned by [schedule] is next due without a date chosen for it (spec household-chores "Adding a chore"
 * and "Editing and deleting a chore", design D8 of fixed-month-and-anytime-chores). [oldSchedule] and [oldDue] belong
 * to the chore being changed, both `null` for a new one.
 * - An anytime chore has no due date.
 * - A chore that keeps its schedule keeps its due date; going back to the day last done and forth again could move a
 *   monthly chore's day, as from 31 March to 28 March.
 * - A chore every interval keeps the day it was last done, so a new interval moves its due date; without one it keeps
 *   its due date, or is due one interval from [today].
 * - A chore on fixed months is due on the first chosen month after [today].
 */
fun defaultDue(oldSchedule: ChoreSchedule?, oldDue: LocalDate?, schedule: ChoreSchedule, today: LocalDate): LocalDate? {
    val kept = oldDue?.takeIf { oldSchedule == schedule && schedule != ChoreSchedule.Anytime }
    return kept ?: when (schedule) {
        ChoreSchedule.Anytime -> null

        is ChoreSchedule.Every -> {
            val lastDone = oldDue?.let { oldSchedule?.lastDone(it) }
            lastDone?.let(schedule.interval::next) ?: oldDue ?: schedule.interval.next(today)
        }

        is ChoreSchedule.InMonths -> schedule.months.nextFrom(today)
    }
}

/**
 * A tick, kept by the screen for its undo time (design D5 of household-chores): the chore [before] the tick and the
 * stored rows of the chore and its completion entry right after it. The tick of an anytime chore leaves the chore
 * alone, so its [after] equals [before].
 */
data class Tick(val before: LocalTask, val after: LocalTask, val completionId: Long)

/** The outcome of scanning the tag of a chore (spec chore-tags, design D3 of chores-by-tag). */
sealed interface ScanResult {
    /** The [chore] can be ticked off; nothing was stored yet, the user is asked first. */
    data class Ready(val chore: Chore) : ScanResult

    /** The chore [name] is ticked off; [tick] undoes it. */
    data class Done(val name: String, val tick: Tick) : ScanResult

    /**
     * Nothing was stored: the chore [name] was done at [at], less than [ChoreRepository.JUST_DONE] ago, by [login]
     * shown as [displayName], both `null` for a completion from another app.
     */
    data class JustDone(val name: String, val login: String?, val displayName: String?, val at: Instant) : ScanResult

    /** The chore list holds no chore with the tag's unique id; nothing was stored. */
    data object NotInList : ScanResult

    /** The chore [name] could not be ticked off, for [reason]; nothing was stored. */
    data class Refused(val name: String, val reason: EditResult) : ScanResult
}

/** The outcome of ticking off a chore. */
sealed interface TickResult {
    /** The tick is stored; [tick] undoes it. */
    data class Done(val tick: Tick) : TickResult

    /** Nothing was stored, for [reason]. */
    data class Refused(val reason: EditResult) : TickResult
}
