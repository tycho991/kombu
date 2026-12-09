package io.github.tycho991.kombu.chores

import java.time.LocalDate
import java.time.Month
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * The calendar months a chore on fixed months is due in (spec household-chores "Chores on fixed months", design D2 of
 * fixed-month-and-anytime-chores). Such a chore falls due on the first day of a chosen month, called a month start.
 * It is stored as month numbers in `X-KOMBU-MONTHS`, such as `4,10`.
 */
public data class FixedMonths(
    /** The chosen months; never empty, and not changed afterwards. */
    public val months: Set<Month>,
) {
    init {
        require(months.isNotEmpty()) { "Fixed months need at least one month" }
    }

    private val sorted: List<Month> get() = months.sorted()

    /** The month starts of the years [years]. */
    private fun starts(years: IntRange): List<LocalDate> =
        sorted.let { chosen -> years.flatMap { year -> chosen.map { LocalDate.of(year, it, 1) } } }

    /**
     * The month start nearest to [day], looking at the year before, the same year and the year after; on a tie the
     * later one. A completion counts for this month (spec household-chores "Due date after a chore on fixed months is
     * done").
     */
    public fun nearestStart(day: LocalDate): LocalDate = starts(day.year - 1..day.year + 1)
        .minWith(compareBy<LocalDate> { abs(ChronoUnit.DAYS.between(day, it)) }.thenByDescending { it })

    /** The due date of a chore done on [done]: the first month start after the one nearest to [done]. */
    public fun nextDue(done: LocalDate): LocalDate = firstStartAfter(nearestStart(done))

    /**
     * The first month start after [today], the default due date of a new or changed chore. On a month start itself it
     * gives the next one, so a chore added on 1 April is not due at once.
     */
    public fun nextFrom(today: LocalDate): LocalDate = firstStartAfter(today)

    /**
     * The day a chore due on [due] counts as last done: the latest month start before the first day of the month of
     * [due]. A due date off the months, set by an older Kombu, still gives a sensible length (spec household-chores
     * "Urgency of a chore").
     */
    public fun lastDone(due: LocalDate): LocalDate {
        val monthOfDue = due.withDayOfMonth(1)
        return starts(due.year - 1..due.year).last { it < monthOfDue }
    }

    /**
     * The interval stored for older versions and other readers: the shortest gap in whole months between two
     * consecutive chosen months, counting round the year end. A single month gives `P12M`.
     */
    public fun fallback(): ChoreInterval {
        val numbers = sorted.map { it.value }
        val gaps = numbers.zipWithNext { a, b -> b - a } + (numbers.first() + MONTHS_PER_YEAR - numbers.last())
        return ChoreInterval(gaps.min(), IntervalUnit.MONTHS)
    }

    /** The months as stored in `X-KOMBU-MONTHS`: month numbers in ascending order, separated by commas. */
    public fun format(): String = sorted.joinToString(",") { it.value.toString() }

    private fun firstStartAfter(day: LocalDate): LocalDate = starts(day.year..day.year + 1).first { it > day }

    /** Reading stored months. */
    public companion object {
        private const val MONTHS_PER_YEAR = 12

        /**
         * The months written as month numbers from 1 to 12 separated by commas, ignoring spaces and duplicates; `null`
         * for an empty list, a number outside 1–12 or anything else.
         */
        public fun parse(text: String?): FixedMonths? {
            val numbers = text?.split(',')?.map { it.trim().toIntOrNull() }
            return if (numbers != null && numbers.all { it in 1..MONTHS_PER_YEAR }) {
                FixedMonths(numbers.filterNotNull().mapTo(mutableSetOf(), Month::of))
            } else {
                null
            }
        }
    }
}
