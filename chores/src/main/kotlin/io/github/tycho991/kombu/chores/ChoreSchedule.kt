package io.github.tycho991.kombu.chores

import java.time.LocalDate

/**
 * How a chore is planned (spec household-chores "Chores in the task list", design D1 of
 * fixed-month-and-anytime-chores): every [Every.interval], in chosen [InMonths.months], or [Anytime]. A task without a
 * schedule is a one-off task.
 */
public sealed interface ChoreSchedule {
    /** Due one [interval] after it was last done. */
    public data class Every(
        /** The interval. */
        public val interval: ChoreInterval,
    ) : ChoreSchedule

    /** Due on the first day of each chosen month. */
    public data class InMonths(
        /** The chosen months. */
        public val months: FixedMonths,
    ) : ChoreSchedule

    /** Done whenever needed: no due date and no urgency. */
    public data object Anytime : ChoreSchedule

    /**
     * The day a chore due on [due] counts as last done: one interval before it, or the month start from
     * [FixedMonths.lastDone]; `null` for [Anytime].
     */
    public fun lastDone(due: LocalDate): LocalDate? = when (this) {
        is Every -> interval.lastDone(due)
        is InMonths -> months.lastDone(due)
        Anytime -> null
    }

    /**
     * The due date of a chore done on [done]: one interval later, or by the chosen months ([FixedMonths.nextDue]);
     * `null` for [Anytime], which has none.
     */
    public fun nextAfter(done: LocalDate): LocalDate? = when (this) {
        is Every -> interval.next(done)
        is InMonths -> months.nextDue(done)
        Anytime -> null
    }

    /** The property values this schedule is stored as. */
    public fun write(): StoredSchedule = when (this) {
        is Every -> StoredSchedule(interval = interval.format(), months = null, anytime = false)
        is InMonths -> StoredSchedule(interval = months.fallback().format(), months = months.format(), anytime = false)
        Anytime -> StoredSchedule(interval = null, months = null, anytime = true)
    }

    /** Reading a stored schedule. */
    public companion object {
        /**
         * The schedule of a task with the texts of `X-KOMBU-INTERVAL` ([interval]) and `X-KOMBU-MONTHS` ([months]) and
         * the anytime marker [anytime]; `null` for a one-off task. In this order:
         * 1. readable months, while the interval is missing, unreadable or their fallback: [InMonths], so an older
         *    Kombu that changed the interval wins;
         * 2. a readable interval: [Every], so an interval set by an older Kombu wins over the marker it kept;
         * 3. the marker: [Anytime].
         */
        public fun read(interval: String?, months: String?, anytime: Boolean): ChoreSchedule? {
            val readInterval = ChoreInterval.parse(interval)
            val readMonths = FixedMonths.parse(months)
            val byMonths = readMonths?.takeIf { readInterval == null || readInterval == it.fallback() }
            return when {
                byMonths != null -> InMonths(byMonths)
                readInterval != null -> Every(readInterval)
                anytime -> Anytime
                else -> null
            }
        }
    }
}

/** The property values of a [ChoreSchedule]; `null` and `false` mean the property is removed. */
public data class StoredSchedule(
    /** The text of `X-KOMBU-INTERVAL`. */
    public val interval: String?,
    /** The text of `X-KOMBU-MONTHS`. */
    public val months: String?,
    /** Whether `X-KOMBU-ANYTIME:1` is set. */
    public val anytime: Boolean,
)
