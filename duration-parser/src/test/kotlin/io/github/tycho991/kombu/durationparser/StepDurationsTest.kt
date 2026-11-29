package io.github.tycho991.kombu.durationparser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Task 1.1 of cooking-mode: spec "Timers from step text", design D1. The sentences are invented. */
class StepDurationsTest {
    private fun single(text: String): StepDuration = StepDurations.find(text).single()

    private fun durations(text: String): List<Duration> = StepDurations.find(text).map { it.min }

    @Nested
    inner class Units {
        @ParameterizedTest
        @CsvSource(
            "Die Zwiebeln 5 Minuten anbraten., 300",
            "5 Minute ruhen lassen, 300",
            "Etwa 5 Min. köcheln, 300",
            "5 min rühren, 300",
            "5min rühren, 300",
            "Fry for 5 minutes., 300",
            "Rest 1 minute., 60",
            "Simmer 5 mins, 300",
            "30 Sekunden mixen, 30",
            "1 Sekunde, 1",
            "30 Sek. pürieren, 30",
            "Blend 20 seconds, 20",
            "Blend 1 second, 1",
            "10 sec pulsieren, 10",
            "Pulse 10 secs, 10",
            "2 Stunden marinieren, 7200",
            "1 Stunde gehen lassen, 3600",
            "2 Std. schmoren, 7200",
            "2 Std schmoren, 7200",
            "2 h backen, 7200",
            "2h backen, 7200",
            "Bake 2 hours, 7200",
            "Bake 1 hour, 3600",
            "Chill 3 hrs, 10800",
            "Chill 1 hr, 3600",
        )
        fun `reads every spelling in German and English`(text: String, seconds: Long) {
            assertEquals(seconds.seconds, single(text).min)
        }

        @Test
        fun `is case-insensitive`() {
            assertEquals(listOf(10.minutes, 2.hours), durations("10 MINUTEN rühren, dann 2 STD. ruhen"))
        }
    }

    @Nested
    inner class Numbers {
        @ParameterizedTest
        @CsvSource(
            "'1,5 Std. schmoren', 5400",
            "'1.5 hours', 5400",
            "'1/2 Stunde quellen lassen', 1800",
            "'1 1/2 Stunden garen', 5400",
            "'½ Stunde ziehen lassen', 1800",
            "'1½ Stunden backen', 5400",
            "'1 ½ Stunden backen', 5400",
            "'¾ Stunde', 2700",
            "'¼ h', 900",
            "'2,25 Min.', 135",
        )
        fun `reads decimals fractions and mixed numbers`(text: String, seconds: Long) {
            assertEquals(seconds.seconds, single(text).min)
        }

        @Test
        fun `rounds to whole seconds`() {
            assertEquals(20.seconds, single("1/3 Minute").min)
        }
    }

    @Nested
    inner class Ranges {
        @ParameterizedTest
        @ValueSource(
            strings = [
                "10–15 Min. köcheln lassen",
                "10-15 Minuten köcheln lassen",
                "10 - 15 Minuten köcheln lassen",
                "10 bis 15 Minuten köcheln lassen",
                "Simmer 10 to 15 minutes",
                "10—15 min",
            ],
        )
        fun `give the lower bound and the upper bound`(text: String) {
            val found = single(text)
            assertEquals(10.minutes, found.min)
            assertEquals(15.minutes, found.max)
        }

        @Test
        fun `keep the range as written`() {
            assertEquals("10–15 Min.", single("Dann 10–15 Min. köcheln lassen").text)
        }

        @Test
        fun `with an upper bound not above the lower one are single durations`() {
            val found = single("15–10 Minuten")
            assertEquals(15.minutes, found.min)
            assertNull(found.max)
        }

        @Test
        fun `of hours with fractions`() {
            val found = single("1–1 1/2 Stunden gehen lassen")
            assertEquals(1.hours, found.min)
            assertEquals(90.minutes, found.max)
        }
    }

    @Nested
    inner class Compounds {
        @ParameterizedTest
        @CsvSource(
            "'1 Std. 30 Min. backen', 5400, '1 Std. 30 Min.'",
            "'1 Stunde und 20 Minuten', 4800, '1 Stunde und 20 Minuten'",
            "'1 hour and 20 minutes', 4800, '1 hour and 20 minutes'",
            "'2h 15min', 8100, '2h 15min'",
            "'1 Std., 10 Min.', 4200, '1 Std., 10 Min.'",
        )
        fun `join hours and minutes`(text: String, seconds: Long, written: String) {
            val found = single(text)
            assertEquals(seconds.seconds, found.min)
            assertEquals(written, found.text)
        }

        @Test
        fun `do not join minutes and hours or hours separated by words`() {
            assertEquals(listOf(30.minutes, 1.hours), durations("30 Minuten rühren, 1 Stunde ruhen"))
            assertEquals(listOf(1.hours, 25.minutes), durations("1 Stunde gehen lassen, dann 25 Minuten backen"))
        }

        @Test
        fun `do not join a range`() {
            assertEquals(2, StepDurations.find("1–2 Std. 10 Min.").size)
        }
    }

    @Nested
    inner class WordForms {
        @ParameterizedTest
        @CsvSource(
            "'eine Stunde ruhen lassen', 3600",
            "'nach einer Stunde wenden', 3600",
            "'eine halbe Stunde ruhen lassen', 1800",
            "'nach einer halben Stunde prüfen', 1800",
            "'eine Viertelstunde quellen lassen', 900",
            "'nach einer Viertelstunde', 900",
            "'bake for half an hour', 1800",
            "'rest for an hour', 3600",
            "'one hour in the fridge', 3600",
            "'a quarter of an hour', 900",
            "'Eine  Halbe   Stunde', 1800",
        )
        fun `are durations`(text: String, seconds: Long) {
            assertEquals(seconds.seconds, single(text).min)
        }

        @Test
        fun `inside longer words are not`() {
            assertTrue(StepDurations.find("keine Stundenangabe, meine stunde").isEmpty())
        }
    }

    @Nested
    inner class Steps {
        @Test
        fun `report several findings in order with their positions`() {
            val text = "Teig 1 Stunde gehen lassen, dann 25 Minuten backen."
            val found = StepDurations.find(text)

            assertEquals(listOf("1 Stunde", "25 Minuten"), found.map { it.text })
            assertEquals(found.map { it.text }, found.map { text.substring(it.start, it.end) })
            assertEquals(listOf(1.hours, 25.minutes), found.map { it.min })
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "Bei 180 Grad in den Ofen schieben",
                "Auf 2 cm ausrollen",
                "Vitamin B12 hinzufügen",
                "Siehe Schritt2",
                "Herd auf Stufe 3 stellen",
                "3 Eier verquirlen",
                "2 Minzblätter und 3 Hähnchenschenkel",
                "Für 4 Personen",
            ],
        )
        fun `without durations give none`(text: String) {
            assertTrue(StepDurations.find(text).isEmpty(), text)
        }

        @Test
        fun `leave out zero and more than a day`() {
            assertTrue(StepDurations.find("0 Minuten, 25 Stunden, 2-30 Stunden").isEmpty())
            assertEquals(24.hours, single("24 Stunden kühlen").min)
        }

        @Test
        fun `never throw`() {
            assertTrue(StepDurations.find("").isEmpty())
            assertTrue(StepDurations.find("1/0 Stunden").isEmpty())
            val random = Random(7)
            val alphabet = "0123456789 ,./½-–bisMinStd.hhourSek"
            repeat(2_000) {
                val text = String(CharArray(random.nextInt(0, 40)) { alphabet[random.nextInt(alphabet.length)] })
                StepDurations.find(text).forEach { assertEquals(it.text, text.substring(it.start, it.end)) }
            }
        }
    }
}
