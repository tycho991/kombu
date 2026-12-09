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
 * household-chores "Urgency of a chore", design D3). `0` means just done, `1` due.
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
         * The urgency [today] of a chore with [interval] that is next due on [due]; a chore without a due date
         * counts as due today, with urgency `1`.
         */
        public fun of(due: LocalDate?, interval: ChoreInterval, today: LocalDate): Urgency {
            if (due == null) return Urgency(DUE_FROM)
            val lastDone = interval.lastDone(due)
            val length = ChronoUnit.DAYS.between(lastDone, due).coerceAtLeast(1)
            val elapsed = ChronoUnit.DAYS.between(lastDone, today)
            return Urgency((elapsed.toDouble() / length).coerceAtLeast(0.0))
        }
    }
}

/** The progress of a room (spec household-chores "Rooms with progress"). */
public data class RoomProgress(
    /** The average over the room's chores of one minus the urgency, at least zero; `1` for a room without chores. */
    public val progress: Double,
    /** How many of the room's chores are due or overdue. */
    public val dueCount: Int,
) {
    /** Computing a room's progress. */
    public companion object {
        /** The progress of a room whose chores have the [urgencies]. */
        public fun of(urgencies: List<Urgency>): RoomProgress = RoomProgress(
            progress = if (urgencies.isEmpty()) 1.0 else urgencies.map { (1 - it.value).coerceAtLeast(0.0) }.average(),
            dueCount = urgencies.count { it.isDue },
        )
    }
}
