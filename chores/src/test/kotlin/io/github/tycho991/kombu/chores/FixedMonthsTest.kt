package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import java.time.Month

/**
 * Task 1.1 of fixed-month-and-anytime-chores: month arithmetic (spec household-chores "Chores on fixed months" and
 * "Due date after a chore on fixed months is done").
 */
class FixedMonthsTest {
    private val aprilAndOctober = FixedMonths(setOf(Month.OCTOBER, Month.APRIL))

    private fun day(month: Int, day: Int, year: Int = 2027) = LocalDate.of(year, month, day)

    @Test
    fun twiceAYear() {
        assertEquals(day(4, 1), aprilAndOctober.nextFrom(day(12, 9, 2026)))
        assertEquals("4,10", aprilAndOctober.format())
        assertEquals(ChoreInterval(6, IntervalUnit.MONTHS), aprilAndOctober.fallback())
    }

    @Test
    fun onceAYear() {
        val march = FixedMonths(setOf(Month.MARCH))
        assertEquals(day(3, 1, 2027), march.nextFrom(day(12, 9, 2026)))
        assertEquals(day(3, 1, 2028), march.nextFrom(day(3, 1, 2027)))
        assertEquals(ChoreInterval(12, IntervalUnit.MONTHS), march.fallback())
    }

    @Test
    fun doneALittleEarly() {
        assertEquals(day(4, 1), aprilAndOctober.nearestStart(day(3, 20)))
        assertEquals(day(10, 1), aprilAndOctober.nextDue(day(3, 20)))
    }

    @Test
    fun doneLate() {
        assertEquals(day(4, 1), aprilAndOctober.nearestStart(day(4, 15)))
        assertEquals(day(10, 1), aprilAndOctober.nextDue(day(4, 15)))
    }

    @Test
    fun doneFarBetween() {
        assertEquals(day(10, 1), aprilAndOctober.nearestStart(day(7, 10)))
        assertEquals(day(4, 1, 2028), aprilAndOctober.nextDue(day(7, 10)))
    }

    @Test
    fun doneInDecemberIsDueInApril() {
        assertEquals(day(4, 1, 2027), aprilAndOctober.nextDue(day(12, 9, 2026)))
    }

    @Test
    fun aTieTakesTheLaterMonth() {
        val februaryAndMarch = FixedMonths(setOf(Month.FEBRUARY, Month.MARCH))
        assertEquals(day(3, 1), februaryAndMarch.nearestStart(day(2, 15)))
        assertEquals(day(2, 1), februaryAndMarch.nearestStart(day(2, 14)))
    }

    @Test
    fun theNearestStartLooksAcrossTheYearEnd() {
        val januaryAndJuly = FixedMonths(setOf(Month.JANUARY, Month.JULY))
        assertEquals(day(1, 1, 2028), januaryAndJuly.nearestStart(day(12, 20)))
        assertEquals(day(7, 1, 2028), januaryAndJuly.nextDue(day(12, 20)))
        assertEquals(day(1, 1, 2027), januaryAndJuly.nearestStart(day(1, 1)))
    }

    @Test
    fun nextFromAMonthStartGivesTheNextOne() {
        assertEquals(day(10, 1), aprilAndOctober.nextFrom(day(4, 1)))
        assertEquals(day(4, 1, 2028), aprilAndOctober.nextFrom(day(10, 1)))
        assertEquals(day(10, 1), aprilAndOctober.nextFrom(day(9, 30)))
    }

    @Test
    fun lastDoneIsTheMonthStartBeforeTheMonthOfTheDueDate() {
        assertEquals(day(4, 1), aprilAndOctober.lastDone(day(10, 1)))
        assertEquals(day(4, 1), aprilAndOctober.lastDone(day(10, 15)))
        assertEquals(day(10, 1, 2026), aprilAndOctober.lastDone(day(4, 1)))
        assertEquals(day(3, 1, 2026), FixedMonths(setOf(Month.MARCH)).lastDone(day(3, 1)))
    }

    @Test
    fun theFallbackIsTheShortestGap() {
        assertEquals(6, FixedMonths(setOf(Month.JANUARY, Month.JULY)).fallback().count)
        assertEquals(3, FixedMonths(setOf(Month.FEBRUARY, Month.JUNE, Month.NOVEMBER)).fallback().count)
        assertEquals(
            ChoreInterval(1, IntervalUnit.MONTHS),
            FixedMonths(setOf(Month.MARCH, Month.APRIL, Month.OCTOBER)).fallback(),
        )
        assertEquals(1, FixedMonths(Month.entries.toSet()).fallback().count)
    }

    @Test
    fun storedMonthsAreRead() {
        assertEquals(aprilAndOctober, FixedMonths.parse(" 10, 4,4"))
        assertEquals(FixedMonths(setOf(Month.DECEMBER)), FixedMonths.parse("12"))
        assertEquals("1,7", FixedMonths.parse("7,1")?.format())
    }

    @Test
    fun unreadableMonthsAreNoMonths() {
        listOf(null, "", " ", "13", "0", "4,13", "4,,10", "april", "4;10", "-4").forEach {
            assertNull(FixedMonths.parse(it), "$it")
        }
    }

    @Test
    fun fixedMonthsNeedAMonth() {
        assertThrows<IllegalArgumentException> { FixedMonths(emptySet()) }
    }
}
