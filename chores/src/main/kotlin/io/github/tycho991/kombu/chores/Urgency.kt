package io.github.tycho991.kombu.chores

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The named level of an [Urgency] (spec household-chores "Urgency of a chore"). */
public enum class UrgencyLevel {
    /** Below 0.75. */
    FINE,

    /** From 0.75. */
    SOON,

    /** From 1. */
    DUE,

    /** From 1.5. */
    OVERDUE,
}

/**
 * How urgent a chore is: the days since it was last done divided by the days of its interval (R3, spec
 * household-chores "Urgency of a chore", design D3 of household-chores and of fixed-month-and-anytime-chores). `0`
 * means just done, `1` due. Anytime chores have none.
 */
@JvmInline
public value class Urgency(
    /** The urgency, at least `0`. */
    public val value: Double,
) {
    /** How far the urgency bar is filled, from `0` to `1`. */
    public val fill: Double get() = value.coerceIn(0.0, 1.0)

    /** The named level of this urgency. */
    public val level: UrgencyLevel
        get() = when {
            value >= OVERDUE_FROM -> UrgencyLevel.OVERDUE
            value >= DUE_FROM -> UrgencyLevel.DUE
            value >= SOON_FROM -> UrgencyLevel.SOON
            else -> UrgencyLevel.FINE
        }

    /** Whether the chore is due or overdue. */
    public val isDue: Boolean get() = value >= DUE_FROM

    /** Computing an urgency. */
    public companion object {
        private const val SOON_FROM = 0.75
        private const val DUE_FROM = 1.0
        private const val OVERDUE_FROM = 1.5

        /**
         * The urgency [today] of a chore with [schedule] that is next due on [due]; `null` for an anytime chore. A
         * chore every interval counts as last done one interval before [due], a chore on fixed months on the month
         * start from [FixedMonths.lastDone]. A chore without a due date counts as due today, with urgency `1`.
         */
        public fun of(due: LocalDate?, schedule: ChoreSchedule, today: LocalDate): Urgency? {
            val lastDone = due?.let(schedule::lastDone)
            return when {
                schedule == ChoreSchedule.Anytime -> null
                lastDone == null -> Urgency(DUE_FROM)
                else -> between(lastDone, due, today)
            }
        }

        private fun between(lastDone: LocalDate, due: LocalDate, today: LocalDate): Urgency {
            val length = ChronoUnit.DAYS.between(lastDone, due).coerceAtLeast(1)
            val elapsed = ChronoUnit.DAYS.between(lastDone, today)
            return Urgency((elapsed.toDouble() / length).coerceAtLeast(0.0))
        }
    }
}

/** The progress of a room (spec household-chores "Rooms with progress"). */
public data class RoomProgress(
    /**
     * The average over the room's chores with an urgency of one minus the urgency, at least zero; `1` for a room
     * without such chores.
     */
    public val progress: Double,
    /** How many of the room's chores are due or overdue. */
    public val dueCount: Int,
) {
    /** Computing a room's progress. */
    public companion object {
        /** The progress of a room whose chores have the [urgencies]; anytime chores have none and are left out. */
        public fun of(urgencies: List<Urgency>): RoomProgress = RoomProgress(
            progress = if (urgencies.isEmpty()) 1.0 else urgencies.map { (1 - it.value).coerceAtLeast(0.0) }.average(),
            dueCount = urgencies.count { it.isDue },
        )
    }
}
