package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

/** Task 1.2 of household-chores: intervals and due dates (spec household-chores "Interval and due date"). */
class ChoreIntervalTest {
    @Test
    fun aWeeklyChoreDoneOnThirdMarchIsDueOnTenthMarch() {
        val weekly = ChoreInterval(1, IntervalUnit.WEEKS)
        assertEquals(LocalDate.of(2027, 3, 10), weekly.next(LocalDate.of(2027, 3, 3)))
        assertEquals("P1W", weekly.format())
    }

    @Test
    fun aMonthlyChoreDoneOnThirtyFirstJanuaryIsDueAtTheEndOfFebruary() {
        val monthly = ChoreInterval(1, IntervalUnit.MONTHS)
        assertEquals(LocalDate.of(2027, 2, 28), monthly.next(LocalDate.of(2027, 1, 31)))
    }

    @Test
    fun daysAddUp() {
        assertEquals(LocalDate.of(2027, 3, 6), ChoreInterval(3, IntervalUnit.DAYS).next(LocalDate.of(2027, 3, 3)))
    }

    @Test
    fun aChoreCountsAsLastDoneOneIntervalBeforeItsDueDate() {
        val due = LocalDate.of(2027, 3, 10)
        assertEquals(LocalDate.of(2027, 3, 7), ChoreInterval(3, IntervalUnit.DAYS).lastDone(due))
        assertEquals(LocalDate.of(2027, 2, 24), ChoreInterval(2, IntervalUnit.WEEKS).lastDone(due))
        assertEquals(LocalDate.of(2027, 2, 10), ChoreInterval(1, IntervalUnit.MONTHS).lastDone(due))
    }

    @Test
    fun halfAnIntervalIsRoundedUpToAWholeDay() {
        val today = LocalDate.of(2027, 3, 1)
        assertEquals(LocalDate.of(2027, 3, 5), ChoreInterval(1, IntervalUnit.WEEKS).halfFrom(today))
        assertEquals(LocalDate.of(2027, 3, 3), ChoreInterval(3, IntervalUnit.DAYS).halfFrom(today))
        assertEquals(LocalDate.of(2027, 3, 2), ChoreInterval(1, IntervalUnit.DAYS).halfFrom(today))
        assertEquals(LocalDate.of(2027, 3, 17), ChoreInterval(1, IntervalUnit.MONTHS).halfFrom(today))
    }

    @Test
    fun storedIntervalsAreRead() {
        assertEquals(ChoreInterval(3, IntervalUnit.DAYS), ChoreInterval.parse("P3D"))
        assertEquals(ChoreInterval(2, IntervalUnit.WEEKS), ChoreInterval.parse(" p2w "))
        assertEquals(ChoreInterval(12, IntervalUnit.MONTHS), ChoreInterval.parse("P12M"))
    }

    @Test
    fun unreadableIntervalsAreNoInterval() {
        listOf(null, "", "P0D", "PT3H", "P1Y", "P1.5W", "3 days", "P12345D", "P-1D").forEach {
            assertNull(ChoreInterval.parse(it), "$it")
        }
    }

    @Test
    fun anIntervalNeedsACountOfAtLeastOne() {
        assertThrows<IllegalArgumentException> { ChoreInterval(0, IntervalUnit.DAYS) }
        assertThrows<IllegalArgumentException> { ChoreInterval(ChoreInterval.MAX_COUNT + 1, IntervalUnit.DAYS) }
    }
}
