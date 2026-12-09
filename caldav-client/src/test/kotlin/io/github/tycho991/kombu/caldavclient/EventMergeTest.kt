package io.github.tycho991.kombu.caldavclient

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Task 1.4 of meal-plan: events are merged per unit, and different changes to one unit collide. */
class EventMergeTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC)
    private val berlin = ZoneId.of("Europe/Berlin")
    private val server = "https://cloud.example.org/".toHttpUrl()

    private val base: VEvent = VEvent.create(
        "m1",
        "Linsensuppe",
        LocalDateTime.parse("2026-12-11T18:30").atZone(berlin),
        LocalDateTime.parse("2026-12-11T19:00").atZone(berlin),
        clock,
    ).apply {
        setRecipe("12", server)
        setServings(4, "4 Portionen")
    }

    private fun copy(edit: VEvent.() -> Unit = {}): VEvent = checkNotNull(VEvent.parse(base.toIcs(), clock)).apply(edit)

    private fun at(text: String) = LocalDateTime.parse(text).atZone(berlin)

    private fun merged(local: VEvent, server: VEvent): VEvent {
        val result = VEvent.merge(base, local, server)
        assertTrue(result is EventMergeResult.Merged, result.toString())
        return checkNotNull(VEvent.parse((result as EventMergeResult.Merged).event.toIcs(), clock))
    }

    private fun collision(local: VEvent, server: VEvent): Set<String> {
        val result = VEvent.merge(base, local, server)
        assertTrue(result is EventMergeResult.Collision, result.toString())
        return (result as EventMergeResult.Collision).units
    }

    @Test
    fun `servings here and a move there both survive`() {
        val local = copy { setServings(6, "6 Portionen") }
        val remote = copy { setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00")) }

        val event = merged(local, remote)

        assertEquals(6, event.servings)
        assertEquals("6 Portionen", event.description)
        assertEquals(at("2026-12-12T18:30").toInstant(), event.times(berlin)?.start)
    }

    @Test
    fun `a move here and new servings there both survive`() {
        val local = copy { setTime(at("2026-12-10T12:30"), at("2026-12-10T13:00")) }
        val remote = copy { setServings(2, "2 servings") }

        val event = merged(local, remote)

        assertEquals(2, event.servings)
        assertEquals(at("2026-12-10T12:30").toInstant(), event.times(berlin)?.start)
    }

    @Test
    fun `a title and a recipe changed on different sides both survive`() {
        val event = merged(copy { summary = "Dal" }, copy { setRecipe("99", server) })

        assertEquals("Dal", event.summary)
        assertEquals("99", event.recipe(server))
    }

    @Test
    fun `the same change on both sides is no conflict`() {
        val event = merged(copy { setServings(6, "6 Portionen") }, copy { setServings(6, "6 Portionen") })

        assertEquals(6, event.servings)
    }

    @Test
    fun `each unit changed differently on both sides collides`() {
        assertEquals(setOf("SUMMARY"), collision(copy { summary = "Dal" }, copy { summary = "Curry" }))
        assertEquals(
            setOf(EventMergeResult.TIME),
            collision(
                copy { setTime(at("2026-12-10T12:30"), at("2026-12-10T13:00")) },
                copy { setTime(at("2026-12-12T12:30"), at("2026-12-12T13:00")) },
            ),
        )
        assertEquals(
            setOf(EventMergeResult.SERVINGS),
            collision(copy { setServings(2, "2 Portionen") }, copy { setServings(6, "6 Portionen") }),
        )
        assertEquals(
            setOf(EventMergeResult.RECIPE),
            collision(copy { setRecipe("1", server) }, copy { clearRecipe() }),
        )
    }

    @Test
    fun `description text changed on the server is kept when servings change here`() {
        val local = copy { setServings(6, "6 Portionen") }
        val remote = copy { setDescription(listOf("4 Portionen", "mit Brot")) }

        val event = merged(local, remote)

        assertEquals("6 Portionen\nmit Brot", event.description)
        assertEquals(6, event.servings)
    }

    @Test
    fun `a reminder added on the server survives a move here, and the zone stays defined`() {
        val local = copy { setTime(at("2026-12-10T12:30"), at("2026-12-10T13:00")) }
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:Kochen\r\nTRIGGER:-PT30M\r\nEND:VALARM\r\n"
        val remote = checkNotNull(VEvent.parse(base.toIcs().replace("END:VEVENT", alarm + "END:VEVENT"), clock))

        val event = merged(local, remote)
        val ics = event.toIcs()

        assertTrue(ics.contains("TRIGGER:-PT30M"))
        assertEquals(1, Regex("BEGIN:VTIMEZONE").findAll(ics).count())
        assertEquals(at("2026-12-10T12:30").toInstant(), event.times(berlin)?.start)
    }

    @Test
    fun `a component changed only here wins the rest, and the server's units are applied to it`() {
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:Kochen\r\nTRIGGER:-PT30M\r\nEND:VALARM\r\n"
        val local = checkNotNull(VEvent.parse(base.toIcs().replace("END:VEVENT", alarm + "END:VEVENT"), clock))
        val remote = copy { summary = "Dal" }

        val event = merged(local, remote)

        assertTrue(event.toIcs().contains("TRIGGER:-PT30M"))
        assertEquals("Dal", event.summary)
    }

    @Test
    fun `a zone defined only on the server is copied into a merge that starts from here`() {
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT30M\r\nEND:VALARM\r\n"
        val utc = VEvent.create(
            "m2",
            "Reste",
            at("2026-12-11T18:30").withZoneSameInstant(ZoneOffset.UTC),
            at("2026-12-11T19:00").withZoneSameInstant(ZoneOffset.UTC),
            clock,
        )
        val local = checkNotNull(VEvent.parse(utc.toIcs().replace("END:VEVENT", alarm + "END:VEVENT"), clock))
        val remote = checkNotNull(VEvent.parse(utc.toIcs(), clock)).apply {
            setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00"))
        }

        val result = VEvent.merge(utc, local, remote)

        val event = (result as EventMergeResult.Merged).event
        assertTrue(event.toIcs().contains("TZID:Europe/Berlin"))
        assertEquals(at("2026-12-12T18:30").toInstant(), event.times(berlin)?.start)
    }

    @Test
    fun `without a base every difference collides`() {
        val result = VEvent.merge(null, copy { summary = "Dal" }, copy())

        assertTrue(result is EventMergeResult.Collision)
    }
}
