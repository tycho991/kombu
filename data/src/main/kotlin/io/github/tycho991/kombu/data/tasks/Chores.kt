package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.RoomProgress
import io.github.tycho991.kombu.chores.Urgency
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
    /** The interval; `null` for a one-off task. */
    val interval: ChoreInterval?,
    val effort: Effort,
    /** The next due date; `null` without one. */
    val due: LocalDate?,
    /** The urgency on the day the chores were read; `null` for a one-off task. */
    val urgency: Urgency?,
    /** Whether a one-off task is completed; a chore stays open. */
    val completed: Boolean,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val uploadError: TaskUploadError? = null,
) {
    /** Whether this is a one-off task, without an interval. */
    val oneOff: Boolean get() = interval == null
}

/** One room of the chore list with its chores, the most urgent first, and its one-off tasks after them. */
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
    val interval: ChoreInterval,
    val effort: Effort,
    /** The next due date; when changing a chore, `null` keeps the day it was last done and moves the due date. */
    val due: LocalDate?,
)

/**
 * A tick, kept by the screen for its undo time (design D5 of household-chores): the chore [before] the tick and the
 * stored rows of the chore and its completion entry right after it.
 */
data class Tick(val before: LocalTask, val after: LocalTask, val completionId: Long)

/** The outcome of ticking off a chore. */
sealed interface TickResult {
    /** The tick is stored; [tick] undoes it. */
    data class Done(val tick: Tick) : TickResult

    /** Nothing was stored, for [reason]. */
    data class Refused(val reason: EditResult) : TickResult
}
