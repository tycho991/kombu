package io.github.tycho991.kombu.data.meals

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalTime

/** Task 2.2 of meal-plan: the slot times line of the plan calendar's description. */
class SlotTimesLineTest {
    private val later = SlotTimes(LocalTime.of(7, 30), LocalTime.of(12, 0), LocalTime.of(19, 0))

    @Test
    fun aDescriptionWithoutTimesGivesTheDefaults() {
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read(null))
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read("Unser Essensplan"))
        assertEquals(LocalTime.of(18, 30), SlotTimesLine.read(null).dinner)
    }

    @Test
    fun linesInEnglishAndGermanAreRead() {
        assertEquals(later, SlotTimesLine.read("Plan\nKombu meal times: 07:30, 12:00, 19:00"))
        assertEquals(later, SlotTimesLine.read("Kombu-Essenszeiten: 7:30,12:00 ,19:00\nmehr"))
    }

    @Test
    fun unorderedOrInvalidTimesGiveTheDefaults() {
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read("Kombu meal times: 12:00, 08:00, 19:00"))
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read("Kombu meal times: 08:00, 12:00, 25:00"))
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read("Kombu meal times: 08:00, 12:60, 19:00"))
        assertEquals(SlotTimes.DEFAULT, SlotTimesLine.read("Mahlzeiten: 07:30, 12:00, 19:00"))
    }

    @Test
    fun writingReplacesTheLineAndKeepsTheOthers() {
        val description = "Unser Plan\nKombu-Essenszeiten: 08:00, 12:30, 18:30\nGuten Appetit\n" +
            "Kombu: 01:00, 02:00, 03:00"

        val written = SlotTimesLine.write(description, later, "Kombu meal times")

        assertEquals("Unser Plan\nKombu meal times: 07:30, 12:00, 19:00\nGuten Appetit", written)
        assertEquals(later, SlotTimesLine.read(written))
    }

    @Test
    fun writingAppendsTheLine() {
        assertEquals(
            "Kombu meal times: 08:00, 12:30, 18:30",
            SlotTimesLine.write(null, SlotTimes.DEFAULT, "Kombu meal times"),
        )
        assertEquals(
            "Kombu meal times: 08:00, 12:30, 18:30",
            SlotTimesLine.write("", SlotTimes.DEFAULT, "Kombu meal times"),
        )
        assertEquals(
            "Plan\nKombu-Essenszeiten: 07:30, 12:00, 19:00",
            SlotTimesLine.write("Plan", later, "Kombu-Essenszeiten"),
        )
    }

    @Test
    fun slotsAreFoundByTheNearestTimeAndTiesGoToTheEarlierSlot() {
        val times = SlotTimes.DEFAULT

        assertEquals(MealSlot.LUNCH, times.slotOf(LocalTime.of(10, 30)))
        assertEquals(MealSlot.BREAKFAST, times.slotOf(LocalTime.of(10, 15)))
        assertEquals(MealSlot.DINNER, times.slotOf(LocalTime.of(23, 30)))
        assertEquals(MealSlot.BREAKFAST, times.slotOf(LocalTime.of(0, 0)))
        assertEquals(MealSlot.LUNCH, times.slotOf(LocalTime.of(15, 30)))
        assertEquals(LocalTime.of(12, 30), times.of(MealSlot.LUNCH))
    }

    @Test
    fun slotTimesMustBeInOrder() {
        assertThrows(IllegalArgumentException::class.java) {
            SlotTimes(LocalTime.of(12, 0), LocalTime.of(8, 0), LocalTime.of(19, 0))
        }
    }
}
