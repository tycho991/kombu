package io.github.tycho991.kombu.data.meals

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * The days the meal sync keeps on the device (spec meal-sync, "Synced period"): from the Monday of the current ISO
 * week minus [WEEKS_BACK] weeks to plus [WEEKS_AHEAD] weeks. ISO weeks keep it independent of the locale; the week
 * view and the recipe's "Plan" action stay within it.
 */
object SyncedPeriod {
    /** The weeks before the current one that are kept. */
    const val WEEKS_BACK: Long = 8

    /** The weeks from the current one on that are kept. */
    const val WEEKS_AHEAD: Long = 26

    /** The first day of the period around [today]. */
    fun firstDay(today: LocalDate): LocalDate = monday(today).minusWeeks(WEEKS_BACK)

    /** The first day after the period around [today]. */
    fun endDay(today: LocalDate): LocalDate = monday(today).plusWeeks(WEEKS_AHEAD)

    /** Whether [date] lies in the period around [today]. */
    fun contains(today: LocalDate, date: LocalDate): Boolean = date >= firstDay(today) && date < endDay(today)

    private fun monday(today: LocalDate): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
