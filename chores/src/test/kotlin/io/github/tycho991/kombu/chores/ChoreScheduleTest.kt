package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.time.LocalDate
import java.time.Month

/**
 * Task 1.2 of fixed-month-and-anytime-chores: which property wins (design D1, spec household-chores "Chores in the
 * task list" and "Chores on fixed months").
 */
class ChoreScheduleTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    fun theScheduleIsRead(
        // The name only labels the case in the report.
        @Suppress("UNUSED_PARAMETER") case: String,
        interval: String?,
        months: String?,
        anytime: Boolean,
        expected: ChoreSchedule?,
    ) {
        assertEquals(expected, ChoreSchedule.read(interval, months, anytime))
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schedules")
    fun aWrittenScheduleIsReadBack(schedule: ChoreSchedule) {
        val stored = schedule.write()
        assertEquals(schedule, ChoreSchedule.read(stored.interval, stored.months, stored.anytime))
    }

    @Test
    fun theStoredValues() {
        assertEquals(StoredSchedule("P1W", null, false), weekly.write())
        assertEquals(StoredSchedule("P6M", "4,10", false), aprilAndOctober.write())
        assertEquals(StoredSchedule(null, null, true), ChoreSchedule.Anytime.write())
    }

    @Test
    fun lastDoneAndNextDueFollowTheSchedule() {
        val day = LocalDate.of(2027, 3, 20)
        assertEquals(LocalDate.of(2027, 3, 13), weekly.lastDone(day))
        assertEquals(LocalDate.of(2027, 3, 27), weekly.nextAfter(day))
        assertEquals(LocalDate.of(2026, 10, 1), aprilAndOctober.lastDone(day))
        assertEquals(LocalDate.of(2027, 10, 1), aprilAndOctober.nextAfter(day))
        assertNull(ChoreSchedule.Anytime.lastDone(day))
        assertNull(ChoreSchedule.Anytime.nextAfter(day))
    }

    private companion object {
        val weekly = ChoreSchedule.Every(ChoreInterval(1, IntervalUnit.WEEKS))
        val aprilAndOctober = ChoreSchedule.InMonths(FixedMonths(setOf(Month.APRIL, Month.OCTOBER)))

        @JvmStatic
        fun cases() = listOf(
            Arguments.of("months with their fallback", "P6M", "4,10", false, aprilAndOctober),
            Arguments.of("months with a changed interval", "P1W", "4,10", false, weekly),
            Arguments.of("months without an interval", null, "4,10", false, aprilAndOctober),
            Arguments.of("months with an unreadable interval", "often", "4,10", false, aprilAndOctober),
            Arguments.of(
                "unreadable months with an interval",
                "P1M",
                "13",
                false,
                ChoreSchedule.Every(ChoreInterval(1, IntervalUnit.MONTHS)),
            ),
            Arguments.of("months and the marker", "P6M", "4,10", true, aprilAndOctober),
            Arguments.of("the marker alone", null, null, true, ChoreSchedule.Anytime),
            Arguments.of("the marker with an interval", "P1W", null, true, weekly),
            Arguments.of("unreadable months and the marker", null, "0", true, ChoreSchedule.Anytime),
            Arguments.of("nothing", null, null, false, null),
            Arguments.of("unreadable everything", "often", "april", false, null),
        )

        @JvmStatic
        fun schedules() = listOf(weekly, aprilAndOctober, ChoreSchedule.Anytime)
    }
}
