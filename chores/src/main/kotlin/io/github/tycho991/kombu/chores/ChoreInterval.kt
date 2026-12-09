package io.github.tycho991.kombu.chores

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The unit of a [ChoreInterval]. */
public enum class IntervalUnit(internal val letter: Char) {
    /** Whole days, `P<n>D`. */
    DAYS('D'),

    /** Whole weeks, `P<n>W`. */
    WEEKS('W'),

    /** Whole months, `P<n>M`; a month end is clamped, so 31 January plus one month is the end of February. */
    MONTHS('M'),
}

/**
 * How often a chore is to be done: [count] days, weeks or months (spec household-chores "Interval and due date",
 * design D3 of household-chores). It is stored as the ISO 8601 duration `P<n>D`, `P<n>W` or `P<n>M` in
 * `X-KOMBU-INTERVAL`.
 */
public data class ChoreInterval(
    /** The number of [unit]s, from 1 to [MAX_COUNT]. */
    public val count: Int,
    /** The unit of the interval. */
    public val unit: IntervalUnit,
) {
    init {
        require(count in 1..MAX_COUNT) { "An interval needs a count from 1 to $MAX_COUNT, not $count" }
    }

    /** The day one interval after [from]. */
    public fun next(from: LocalDate): LocalDate = when (unit) {
        IntervalUnit.DAYS -> from.plusDays(count.toLong())
        IntervalUnit.WEEKS -> from.plusWeeks(count.toLong())
        IntervalUnit.MONTHS -> from.plusMonths(count.toLong())
    }

    /** The day a chore due on [due] counts as last done: one interval before it. */
    public fun lastDone(due: LocalDate): LocalDate = when (unit) {
        IntervalUnit.DAYS -> due.minusDays(count.toLong())
        IntervalUnit.WEEKS -> due.minusWeeks(count.toLong())
        IntervalUnit.MONTHS -> due.minusMonths(count.toLong())
    }

    /**
     * The day half an interval after [from], rounded up to a whole day, at least one day after it: where a chore
     * from the starter catalog starts (spec household-chores "Starting from the catalog", design D13).
     */
    public fun halfFrom(from: LocalDate): LocalDate {
        val days = ChronoUnit.DAYS.between(from, next(from))
        return from.plusDays(((days + 1) / 2).coerceAtLeast(1))
    }

    /** The interval as stored in `X-KOMBU-INTERVAL`, such as `P1W`. */
    public fun format(): String = "P$count${unit.letter}"

    /** Reading a stored interval. */
    public companion object {
        /** The largest count an interval may have; about 27 years in days. */
        public const val MAX_COUNT: Int = 9_999

        private val PATTERN = Regex("""P(\d{1,4})([DWM])""", RegexOption.IGNORE_CASE)

        /** The interval written as `P<n>D`, `P<n>W` or `P<n>M`, ignoring case and surrounding spaces; else `null`. */
        public fun parse(text: String?): ChoreInterval? {
            val match = text?.trim()?.let(PATTERN::matchEntire)
            val count = match?.groupValues?.get(1)?.toInt()?.takeIf { it >= 1 } ?: return null
            val letter = match.groupValues[2].uppercase().single()
            return ChoreInterval(count, IntervalUnit.entries.first { it.letter == letter })
        }
    }
}
