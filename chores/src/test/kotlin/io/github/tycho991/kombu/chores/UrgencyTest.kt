package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.Month

/**
 * Task 1.2 of household-chores and 1.3 of fixed-month-and-anytime-chores: urgency, effort and room progress (spec
 * household-chores "Urgency of a chore" and "Rooms with progress").
 */
class UrgencyTest {
    private val today = LocalDate.of(2027, 5, 20)
    private val weekly = ChoreInterval(1, IntervalUnit.WEEKS)

    private fun of(due: LocalDate?, interval: ChoreInterval, today: LocalDate) =
        requireNotNull(Urgency.of(due, ChoreSchedule.Every(interval), today))

    private fun weeklyDoneDaysAgo(days: Long) = of(weekly.next(today.minusDays(days)), weekly, today)

    @Test
    fun halfway() {
        val urgency = weeklyDoneDaysAgo(4)
        assertEquals(4.0 / 7, urgency.value, DELTA)
        assertEquals(4.0 / 7, urgency.fill, DELTA)
        assertEquals(UrgencyLevel.FINE, urgency.level)
        assertFalse(urgency.isDue)
    }

    @Test
    fun overdue() {
        val urgency = weeklyDoneDaysAgo(11)
        assertEquals(1.0, urgency.fill, DELTA)
        assertEquals(UrgencyLevel.OVERDUE, urgency.level)
        assertTrue(urgency.isDue)
    }

    @Test
    fun theLevelsStartAtTheirThresholds() {
        val daily = ChoreInterval(4, IntervalUnit.DAYS)
        fun level(daysAgo: Long) = of(daily.next(today.minusDays(daysAgo)), daily, today).level
        assertEquals(UrgencyLevel.FINE, level(2))
        assertEquals(UrgencyLevel.SOON, level(3))
        assertEquals(UrgencyLevel.DUE, level(4))
        assertEquals(UrgencyLevel.DUE, level(5))
        assertEquals(UrgencyLevel.OVERDUE, level(6))
    }

    @Test
    fun aChoreDueLaterThanOneIntervalIsNotNegative() {
        val urgency = of(today.plusDays(30), weekly, today)
        assertEquals(0.0, urgency.value, DELTA)
    }

    @Test
    fun aChoreWithoutDueDateIsDue() {
        assertEquals(UrgencyLevel.DUE, of(null, weekly, today).level)
    }

    @Test
    fun aMonthlyChoreUsesTheLengthOfItsMonth() {
        val monthly = ChoreInterval(1, IntervalUnit.MONTHS)
        val urgency = of(LocalDate.of(2027, 3, 1), monthly, LocalDate.of(2027, 2, 15))
        assertEquals(14.0 / 28, urgency.value, DELTA)
    }

    @Test
    fun fixedMonths() {
        val urgency = requireNotNull(Urgency.of(LocalDate.of(2027, 10, 1), aprilAndOctober, LocalDate.of(2027, 7, 1)))
        assertEquals(91.0 / 183, urgency.value, DELTA)
        assertEquals(UrgencyLevel.FINE, urgency.level)
    }

    @Test
    fun aDueDateOffTheMonths() {
        val urgency = requireNotNull(Urgency.of(LocalDate.of(2027, 10, 15), aprilAndOctober, LocalDate.of(2027, 7, 1)))
        assertEquals(91.0 / 197, urgency.value, DELTA)
    }

    @Test
    fun aChoreOnFixedMonthsWithoutDueDateIsDue() {
        assertEquals(UrgencyLevel.DUE, Urgency.of(null, aprilAndOctober, today)?.level)
    }

    @Test
    fun anAnytimeChoreHasNoUrgency() {
        assertNull(Urgency.of(today, ChoreSchedule.Anytime, today))
        assertNull(Urgency.of(null, ChoreSchedule.Anytime, today))
    }

    @Test
    fun twoRooms() {
        val kitchen = RoomProgress.of(listOf(Urgency(0.5), Urgency(1.0)))
        val bath = RoomProgress.of(listOf(Urgency(0.25)))
        assertEquals(0.25, kitchen.progress, DELTA)
        assertEquals(1, kitchen.dueCount)
        assertEquals(0.75, bath.progress, DELTA)
        assertEquals(0, bath.dueCount)
    }

    @Test
    fun overdueChoresCountAsNothingDoneButNotLess() {
        assertEquals(0.5, RoomProgress.of(listOf(Urgency(2.0), Urgency(0.0))).progress, DELTA)
    }

    @Test
    fun aRoomWithoutChoresIsComplete() {
        assertEquals(RoomProgress(1.0, 0), RoomProgress.of(emptyList()))
    }

    @Test
    fun effortIsReadAndWritten() {
        assertEquals(Effort.LIGHT, Effort.parse("1"))
        assertEquals(Effort.HEAVY, Effort.parse(" 3 "))
        assertEquals(Effort.MEDIUM, Effort.parse(null))
        assertEquals(Effort.MEDIUM, Effort.parse("heavy"))
        assertEquals("2", Effort.MEDIUM.format())
    }

    private companion object {
        const val DELTA = 1e-9
        val aprilAndOctober = ChoreSchedule.InMonths(FixedMonths(setOf(Month.APRIL, Month.OCTOBER)))
    }
}
