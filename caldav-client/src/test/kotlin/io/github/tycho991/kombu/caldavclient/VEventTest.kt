package io.github.tycho991.kombu.caldavclient

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Tasks 1.2 and 1.3 of meal-plan: events are read and written with ical4j, keeping everything Kombu does not use. */
class VEventTest {
    private val now = Instant.parse("2026-12-04T10:15:30.500Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val stamp = "20261204T101530Z"
    private val berlin = ZoneId.of("Europe/Berlin")
    private val server = "https://cloud.example.org/".toHttpUrl()

    private fun fixture(name: String): String = checkNotNull(javaClass.getResource("/vevent/$name")) { name }.readText()

    private fun read(name: String): VEvent = checkNotNull(VEvent.parse(fixture(name), clock))

    /** The content lines of an iCalendar object, unfolded. */
    private fun lines(ics: String): List<String> =
        ics.replace("\r\n ", "").replace("\r\n\t", "").split("\r\n").filter { it.isNotEmpty() }

    /** Quotes only around parameter values that need them, as ical4j writes them (RFC 5545). */
    private fun canonical(line: String): String = line.replace(Regex("""="([^":;,]*)"""")) { "=" + it.groupValues[1] }

    private fun name(line: String): String = line.substringBefore(':').substringBefore(';')

    private fun linesWithout(ics: String, vararg names: String): List<String> =
        lines(ics).map(::canonical).filterNot { name(it) in names }

    private fun berlin(text: String): Instant = LocalDateTime.parse(text).atZone(berlin).toInstant()

    private fun reread(event: VEvent): VEvent = checkNotNull(VEvent.parse(event.toIcs(), clock))

    // Reading

    @ParameterizedTest
    @ValueSource(strings = ["nextcloud-calendar.ics", "weekly.ics", "all-day.ics", "utc-duration.ics", "floating.ics"])
    fun `an event read and written unchanged keeps every line`(name: String) {
        assertEquals(lines(fixture(name)).map(::canonical), lines(read(name).toIcs()).map(::canonical))
    }

    @Test
    fun `text that is no event is not read`() {
        assertNull(VEvent.parse("no calendar"))
        val task = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\nUID:1\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"
        assertNull(VEvent.parse(task))
    }

    @Test
    fun `the properties of an event from Nextcloud Calendar are read`() {
        val event = read("nextcloud-calendar.ics")

        assertEquals("3f1c2a8e-meal-1", event.uid)
        assertEquals("Linsensuppe", event.summary)
        assertEquals("Rest vom Sonntag", event.description)
        assertNull(event.url)
        assertEquals(2, event.sequence)
        assertEquals(Instant.parse("2026-12-01T09:00:00Z"), event.created)
        assertEquals(Instant.parse("2026-12-01T09:00:00Z"), event.lastModified)
        assertFalse(event.recurring)
        assertEquals(
            EventTimes(berlin("2026-12-07T18:30"), berlin("2026-12-07T19:00"), allDay = false),
            event.times(ZoneOffset.UTC),
        )
    }

    @Test
    fun `utc times with a duration, dates and floating times are read`() {
        assertEquals(
            EventTimes(Instant.parse("2026-12-06T09:30:00Z"), Instant.parse("2026-12-06T11:00:00Z"), false),
            read("utc-duration.ics").times(berlin),
        )
        assertEquals(
            EventTimes(berlin("2026-12-12T00:00"), berlin("2026-12-13T00:00"), allDay = true),
            read("all-day.ics").times(berlin),
        )
        assertEquals(
            EventTimes(berlin("2026-12-08T12:00"), berlin("2026-12-08T12:00"), allDay = false),
            read("floating.ics").times(berlin),
        )
    }

    @Test
    fun `an all-day event without end lasts one day, and an event without start has no times`() {
        val ics = fixture("all-day.ics").replace("DTEND;VALUE=DATE:20261213\r\n", "")
        val noStart = fixture("floating.ics").replace("DTSTART:20261208T120000\r\n", "")

        assertEquals(berlin("2026-12-13T00:00"), checkNotNull(VEvent.parse(ics)).times(berlin)?.end)
        assertNull(checkNotNull(VEvent.parse(noStart)).times(berlin))
        assertTrue(checkNotNull(VEvent.parse(noStart)).occurrences(now, now.plusSeconds(1), berlin).isEmpty())
    }

    @Test
    fun `occurrences of a weekly event follow its rule, its exceptions and its overrides`() {
        val event = read("weekly.ics")
        val from = Instant.parse("2026-12-07T00:00:00Z")
        val to = Instant.parse("2026-12-28T00:00:00Z")

        val occurrences = event.occurrences(from, to, berlin)

        assertTrue(event.recurring)
        assertEquals(
            listOf(Instant.parse("2026-12-19T12:00:00Z"), Instant.parse("2026-12-25T18:00:00Z")),
            occurrences.map { it.start },
        )
        assertEquals(Instant.parse("2026-12-25T19:00:00Z"), occurrences.last().end)
    }

    @Test
    fun `a weekly event includes its first occurrence and weekly dates expand too`() {
        val end = "DTEND;VALUE=DATE:20261213\r\n"
        val dates = fixture("all-day.ics").replace(end, end + "RRULE:FREQ=WEEKLY;COUNT=3\r\n")
        val event = checkNotNull(VEvent.parse(dates))

        val occurrences = event.occurrences(berlin("2026-12-01T00:00"), berlin("2027-01-31T00:00"), berlin)

        assertEquals(
            listOf("2026-12-12T00:00", "2026-12-19T00:00", "2026-12-26T00:00").map(::berlin),
            occurrences.map { it.start },
        )
        assertTrue(occurrences.all { it.allDay })
    }

    @Test
    fun `an event that does not repeat has one occurrence in a period that it overlaps`() {
        val event = read("nextcloud-calendar.ics")

        assertEquals(1, event.occurrences(berlin("2026-12-07T00:00"), berlin("2026-12-14T00:00"), berlin).size)
        assertTrue(event.occurrences(berlin("2026-12-08T00:00"), berlin("2026-12-14T00:00"), berlin).isEmpty())
    }

    // Writing

    @Test
    fun `unknown properties survive a changed summary`() {
        val event = read("nextcloud-calendar.ics")

        event.summary = "Rote Linsensuppe"
        val written = event.toIcs()

        assertEquals(
            linesWithout(fixture("nextcloud-calendar.ics"), "SUMMARY", "DTSTAMP", "LAST-MODIFIED", "SEQUENCE"),
            linesWithout(written, "SUMMARY", "DTSTAMP", "LAST-MODIFIED", "SEQUENCE"),
        )
        val lines = lines(written)
        assertTrue("SUMMARY:Rote Linsensuppe" in lines)
        assertTrue("LAST-MODIFIED:$stamp" in lines && "DTSTAMP:$stamp" in lines)
        assertTrue("SEQUENCE:3" in lines)
        assertTrue("X-OTHER-APP:value" in lines && "TRIGGER:-PT15M" in lines)
        assertTrue(lines.any { it.startsWith("ATTENDEE") })
    }

    @Test
    fun `moving an event writes its zone and raises the sequence from 0`() {
        val event = read("utc-duration.ics")

        event.setTime(
            LocalDateTime.parse("2026-12-08T12:30").atZone(berlin),
            LocalDateTime.parse("2026-12-08T13:00").atZone(berlin),
        )
        val lines = lines(event.toIcs())

        assertTrue("DTSTART;TZID=Europe/Berlin:20261208T123000" in lines, lines.toString())
        assertTrue("DTEND;TZID=Europe/Berlin:20261208T130000" in lines)
        assertFalse(lines.any { it.startsWith("DURATION") })
        assertTrue("SEQUENCE:1" in lines)
        assertEquals(1, lines.count { it == "BEGIN:VTIMEZONE" })
        assertEquals(
            EventTimes(berlin("2026-12-08T12:30"), berlin("2026-12-08T13:00"), false),
            reread(event).times(berlin),
        )
    }

    @Test
    fun `moving an event in a zone it already defines adds no second definition`() {
        val event = read("nextcloud-calendar.ics")

        event.setTime(
            LocalDateTime.parse("2026-12-09T12:30").atZone(berlin),
            LocalDateTime.parse("2026-12-09T13:00").atZone(berlin),
        )

        assertEquals(1, lines(event.toIcs()).count { it == "BEGIN:VTIMEZONE" })
        assertEquals(3, event.sequence)
        assertEquals(1, lines(event.toIcs()).count { it == "BEGIN:VALARM" })
    }

    @Test
    fun `an event Kombu creates is readable at its local time with its zone`() {
        val event = VEvent.create(
            uid = "new-1",
            summary = "Linsensuppe",
            start = LocalDateTime.parse("2026-12-07T18:30").atZone(berlin),
            end = LocalDateTime.parse("2026-12-07T19:00").atZone(berlin),
            clock = clock,
        )
        val lines = lines(event.toIcs())

        assertTrue("BEGIN:VEVENT" in lines && "UID:new-1" in lines && "SUMMARY:Linsensuppe" in lines)
        assertTrue("DTSTART;TZID=Europe/Berlin:20261207T183000" in lines)
        assertTrue("DTEND;TZID=Europe/Berlin:20261207T190000" in lines)
        assertTrue("TZID:Europe/Berlin" in lines && "VERSION:2.0" in lines)
        assertTrue("CREATED:$stamp" in lines)
        assertNull(event.sequence)
        val again = reread(event)
        assertEquals(berlin("2026-12-07T18:30"), again.times(ZoneOffset.UTC)?.start)
        assertEquals("Linsensuppe", again.summary)
    }

    @Test
    fun `an event created in UTC carries no zone definition`() {
        val start = LocalDateTime.parse("2026-12-07T18:30").atZone(ZoneOffset.UTC)
        val event = VEvent.create("u", "Reste", start, start.plusMinutes(30), clock)

        assertFalse(lines(event.toIcs()).contains("BEGIN:VTIMEZONE"))
        assertEquals(start.toInstant(), reread(event).times(berlin)?.start)
    }

    // Recipe

    @Test
    fun `the recipe is written to its own property and as link`() {
        val event = read("floating.ics")

        event.setRecipe("1234", server)
        val again = reread(event)

        assertTrue("X-KOMBU-RECIPE:1234" in lines(event.toIcs()))
        assertEquals("https://cloud.example.org/index.php/apps/cookbook/#/recipe/1234", again.url)
        assertEquals("1234", again.recipe(server))
    }

    @Test
    fun `the recipe is read from the link alone`() {
        val event = read("floating.ics")
        event.setRecipe("1234", server)
        val ics = event.toIcs().replace("X-KOMBU-RECIPE:1234\r\n", "")

        assertEquals("1234", checkNotNull(VEvent.parse(ics)).recipe(server))
        assertNull(checkNotNull(VEvent.parse(ics)).recipe("https://other.example.org/".toHttpUrl()))
    }

    @Test
    fun `a link to another site gives no recipe and stays`() {
        val ics = fixture("floating.ics").replace("SUMMARY:Reste", "SUMMARY:Reste\r\nURL:https://example.org/rezept")
        val event = checkNotNull(VEvent.parse(ics))

        assertNull(event.recipe(server))
        event.summary = "Reste vom Vortag"
        assertEquals("https://example.org/rezept", reread(event).url)
    }

    @Test
    fun `recipe links are matched on the server's path`() {
        val sub = "https://example.org/nextcloud/".toHttpUrl()
        val link = VEvent.recipeLink("77", sub)

        assertEquals("https://example.org/nextcloud/index.php/apps/cookbook/#/recipe/77", link)
        assertEquals("77", VEvent.recipeIdOf(link, sub))
        assertNull(VEvent.recipeIdOf(link, server))
        assertNull(VEvent.recipeIdOf("https://example.org/nextcloud/index.php/apps/cookbook/#/", sub))
        assertNull(VEvent.recipeIdOf("not a link", sub))
    }

    @Test
    fun `clearing the recipe removes both properties`() {
        val event = read("floating.ics")
        event.setRecipe("1234", server)

        event.clearRecipe()

        assertNull(event.url)
        assertNull(event.recipe(server))
        assertFalse(event.toIcs().contains("X-KOMBU-RECIPE"))
    }

    // Servings

    @Test
    fun `setting servings writes the property and one line first`() {
        val event = read("nextcloud-calendar.ics")

        event.setServings(4, "4 Portionen")

        assertTrue("X-KOMBU-SERVINGS:4" in lines(event.toIcs()))
        assertEquals("4 Portionen\nRest vom Sonntag", reread(event).description)
        assertEquals(4, reread(event).servings)
    }

    @Test
    fun `changing servings written in another language replaces the line`() {
        val event = read("floating.ics")
        event.setServings(2, "2 servings")

        event.setServings(3, "3 Portionen")

        assertEquals("3 Portionen", reread(event).description)
        assertEquals(3, reread(event).servings)
        assertEquals(1, lines(event.toIcs()).count { it.startsWith("X-KOMBU-SERVINGS") })
    }

    @Test
    fun `servings are read from the line alone`() {
        val line = "SUMMARY:Reste\r\nDESCRIPTION:6 Portionen\\nmit Brot"
        val ics = fixture("floating.ics").replace("SUMMARY:Reste", line)

        assertEquals(6, checkNotNull(VEvent.parse(ics)).servings)
        assertNull(read("floating.ics").servings)
    }

    @Test
    fun `an unreadable servings property gives no servings and stays`() {
        val ics = fixture("floating.ics").replace("SUMMARY:Reste", "SUMMARY:Reste\r\nX-KOMBU-SERVINGS:viele")
        val event = checkNotNull(VEvent.parse(ics))

        assertNull(event.servings)
        event.summary = "Reste vom Vortag"
        assertTrue("X-KOMBU-SERVINGS:viele" in lines(event.toIcs()))
    }

    @Test
    fun `clearing servings removes the property and the lines`() {
        val event = read("nextcloud-calendar.ics")
        event.setServings(4, "4 servings")

        event.clearServings()

        assertNull(reread(event).servings)
        assertEquals("Rest vom Sonntag", reread(event).description)
        assertFalse(event.toIcs().contains("X-KOMBU-SERVINGS"))
        val only = read("floating.ics").apply {
            setServings(1, "1 serving")
            clearServings()
        }
        assertNull(only.description)
    }

    @Test
    fun `servings must be positive`() {
        assertThrows(IllegalArgumentException::class.java) { read("floating.ics").setServings(0, "0 servings") }
    }

    @Test
    fun `servings lines are known in English and German`() {
        assertEquals(1, ServingsLines.servingsOf("1 serving"))
        assertEquals(4, ServingsLines.servingsOf(" 4 Servings "))
        assertEquals(1, ServingsLines.servingsOf("1 Portion"))
        assertEquals(12, ServingsLines.servingsOf("12 portionen"))
        assertNull(ServingsLines.servingsOf("0 Portionen"))
        assertNull(ServingsLines.servingsOf("4 Portionen Reis"))
        assertEquals(listOf("mit Brot"), ServingsLines.otherLines("4 servings\n\nmit Brot"))
        assertTrue(ServingsLines.otherLines(null).isEmpty())
    }

    @Test
    fun `sameContent ignores the stamps`() {
        val first = read("nextcloud-calendar.ics")
        val second = read("nextcloud-calendar.ics")
        second.summary = "Linsensuppe"

        assertTrue(first.sameContent(second))
        second.summary = "Anders"
        assertFalse(first.sameContent(second))
        assertNotNull(second.lastModified)
    }
}
