package io.github.tycho991.kombu.caldavclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Task 1.5 of meal-plan: calendars and events on a CalDAV server, with conflicts reported. */
class CalDavEventsTest {
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private val berlin = ZoneId.of("Europe/Berlin")
    private lateinit var credentials: NextcloudCredentials

    @BeforeEach
    fun start() {
        web.dispatcher = server
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private fun <T> NextcloudResult<T>.value(): T = (this as NextcloudResult.Success).value

    private fun at(text: String) = LocalDateTime.parse(text).atZone(berlin)

    private fun meal(uid: String, start: String, summary: String = "Linsensuppe"): String =
        VEvent.create(uid, summary, at(start), at(start).plusMinutes(30)).toIcs()

    private suspend fun plan(name: String = "Essensplan", writable: Boolean = true): EventCalendar {
        server.addCollection(name, components = setOf(FakeCalDavServer.VEVENT), writable = writable)
        return client.calendars(credentials).value().single { it.name == name }
    }

    @Test
    fun `own and shared calendars are found, task lists for tasks only are not`() = runTest {
        server.addCollection("Essensplan", components = setOf(FakeCalDavServer.VEVENT), description = "Woche")
        server.addCollection(
            "Geteilt",
            components = setOf(FakeCalDavServer.VEVENT),
            writable = false,
            owner = "/remote.php/dav/principals/users/sam/",
        )
        server.addCollection("Einkauf", components = setOf(FakeCalDavServer.VTODO))
        server.addCollection("Persönlich", components = setOf(FakeCalDavServer.VEVENT, FakeCalDavServer.VTODO))

        val calendars = client.calendars(credentials).value().sortedBy { it.name }

        assertEquals(listOf("Essensplan", "Geteilt", "Persönlich"), calendars.map { it.name })
        assertEquals(listOf(true, false, true), calendars.map { it.owned })
        assertEquals(listOf(true, false, true), calendars.map { it.writable })
        assertEquals("Woche", calendars[0].description)
        assertTrue(calendars.all { it.ctag != null && it.href.encodedPath.endsWith("/") })
        assertTrue(client.taskLists(credentials).value().any { it.name == "Persönlich" })
    }

    /** list-sharing 5.3: Nextcloud's contact birthdays calendar grants write-properties, yet no content writes. */
    @Test
    fun `a read-only calendar is not writable, whether or not the server grants write-properties`() = runTest {
        server.addCollection("Geburtstage", components = setOf(FakeCalDavServer.VEVENT), writable = false)

        assertFalse(client.calendars(credentials).value().single().writable)
        server.nextcloud = false
        assertFalse(client.calendars(credentials).value().single().writable)
    }

    @Test
    fun `an account without calendars finds none and no error`() = runTest {
        server.addCollection("Einkauf")

        assertEquals(NextcloudResult.Success(emptyList<EventCalendar>()), client.calendars(credentials))
    }

    @Test
    fun `a new calendar accepts events only and is owned and writable`() = runTest {
        val created = client.createCalendar(credentials, "Essensplan", "#2E7D32").value()

        assertEquals("Essensplan", created.name)
        assertTrue(created.owned && created.writable)
        assertEquals(0xFF2E7D32.toInt(), created.color)
        assertEquals(setOf(FakeCalDavServer.VEVENT), server.stored.getValue(created.href.encodedPath).components)
        assertEquals(listOf(created), client.calendars(credentials).value())
        assertTrue(client.taskLists(credentials).value().isEmpty())
    }

    @Test
    fun `the owner changes the description for everyone`() = runTest {
        val calendar = plan()

        val result = client.setCalendarDescription(credentials, calendar, "Kombu: 08:00, 12:30, 19:00 & mehr")

        assertEquals(NextcloudResult.Success(DescriptionResult.Written), result)
        assertEquals(
            "Kombu: 08:00, 12:30, 19:00 & mehr",
            server.stored.getValue(calendar.href.encodedPath).description,
        )
        assertEquals("Kombu: 08:00, 12:30, 19:00 & mehr", client.calendars(credentials).value().single().description)
    }

    @Test
    fun `a description the server refuses inside its multistatus answer is a failure`() = runTest {
        val calendar = plan()
        server.refusedProperty = "HTTP/1.1 403 Forbidden"

        val result = client.setCalendarDescription(credentials, calendar, "Kombu: 08:00, 12:30, 19:00")

        assertEquals(NextcloudResult.Failure(NextcloudError.ServerError(403)), result)
    }

    @Test
    fun `a description of a shared calendar is not sent`() = runTest {
        server.addCollection(
            "Plan",
            components = setOf(FakeCalDavServer.VEVENT),
            owner = "/remote.php/dav/principals/users/sam/",
        )
        val calendar = client.calendars(credentials).value().single()
        val requests = server.log.size

        val result = client.setCalendarDescription(credentials, calendar, "Mine")

        assertEquals(NextcloudResult.Success(DescriptionResult.NotOwner), result)
        assertEquals(requests, server.log.size)
    }

    @Test
    fun `events of a period are listed with etags and fetched with the same etags`() = runTest {
        val calendar = plan()
        val path = calendar.href.encodedPath
        server.putObject(path, "old.ics", meal("old", "2026-11-02T18:30"))
        val a = server.putObject(path, "a.ics", meal("a", "2026-12-08T18:30"))
        server.putObject(path, "b.ics", meal("b", "2026-12-10T12:30"))
        val rule = "RRULE:FREQ=WEEKLY\r\nEND:VEVENT"
        val weekly = VEvent.parse(meal("w", "2025-12-04T19:00").replace("END:VEVENT", rule))
        server.putObject(path, "w.ics", checkNotNull(weekly).toIcs())

        val entries = client.eventEntries(
            credentials,
            calendar,
            at("2026-12-07T00:00").toInstant(),
            at("2026-12-14T00:00").toInstant(),
        ).value()
        val fetched = client.fetchEvents(credentials, calendar, entries.map { it.href }).value()

        assertEquals(setOf("a.ics", "b.ics", "w.ics"), entries.map { it.href.pathSegments.last() }.toSet())
        assertEquals(a, entries.single { it.href.pathSegments.last() == "a.ics" }.etag)
        assertEquals(entries.map { it.etag }.toSet(), fetched.map { it.etag }.toSet())
        assertTrue(fetched.all { VEvent.parse(it.ics) != null })
    }

    @Test
    fun `events are created, changed and deleted guarded by their etags`() = runTest {
        val calendar = plan()
        val href = calendar.eventHref("m1")

        val created = client.putEvent(credentials, href, meal("m1", "2026-12-11T18:30"), Expected.New).value()
        val etag = (created as WriteResult.Written).etag!!
        val taken = client.putEvent(credentials, href, meal("m1", "2026-12-11T18:30"), Expected.New).value()
        val changed = client.putEvent(
            credentials,
            href,
            meal("m1", "2026-12-12T18:30"),
            Expected.Version(etag),
        ).value() as WriteResult.Written
        val stale = client.putEvent(credentials, href, meal("m1", "2026-12-13T18:30"), Expected.Version(etag)).value()
        val deleted = client.deleteEvent(credentials, href, changed.etag!!).value()
        val gone = client.putEvent(credentials, href, meal("m1", "2026-12-13T18:30"), Expected.Version(etag)).value()

        assertEquals(WriteResult.Conflict, taken)
        assertEquals(WriteResult.Conflict, stale)
        assertEquals(WriteResult.Written(null), deleted)
        assertEquals(WriteResult.Gone, gone)
        assertFalse(server.stored.getValue(calendar.href.encodedPath).objects.containsKey("m1.ics"))
        assertEquals(WriteResult.Gone, client.deleteEvent(credentials, href, etag).value())
    }

    @Test
    fun `writes into a calendar shared read-only report it as read-only and change nothing`() = runTest {
        val calendar = plan(writable = false)
        val etag = server.putObject(calendar.href.encodedPath, "m1.ics", meal("m1", "2026-12-11T18:30"))
        val href = calendar.eventHref("m1")

        assertEquals(
            WriteResult.ReadOnly,
            client.putEvent(credentials, href, meal("m1", "2026-12-12T18:30"), Expected.Version(etag)).value(),
        )
        assertEquals(WriteResult.ReadOnly, client.deleteEvent(credentials, href, etag).value())
        assertEquals(
            WriteResult.ReadOnly,
            client.putEvent(credentials, calendar.eventHref("new"), meal("new", "2026-12-12T18:30"), Expected.New)
                .value(),
        )
        assertEquals(etag, server.stored.getValue(calendar.href.encodedPath).objects.getValue("m1.ics").etag)
    }

    @Test
    fun `failures of event calls are reported, not thrown`() = runTest {
        val calendar = plan()
        val from = Instant.parse("2026-12-07T00:00:00Z")

        server.fail(401)
        assertEquals(NextcloudResult.Failure(NextcloudError.Unauthorized), client.calendars(credentials))
        server.heal()
        server.fail(500) { it.method == "REPORT" }
        assertEquals(
            NextcloudResult.Failure(NextcloudError.ServerError(500)),
            client.eventEntries(credentials, calendar, from, from.plusSeconds(60)),
        )
        server.heal()
        server.drop { it.method == "PUT" }
        assertEquals(
            NextcloudResult.Failure(NextcloudError.Unreachable),
            client.putEvent(credentials, calendar.eventHref("x"), meal("x", "2026-12-11T18:30"), Expected.New),
        )
        server.heal()
        server.fail(500) { it.method == "PROPPATCH" }
        assertEquals(
            NextcloudResult.Failure(NextcloudError.ServerError(500)),
            client.setCalendarDescription(credentials, calendar, "x"),
        )
        server.heal()
        server.fail(500) { it.method == "MKCALENDAR" }
        assertTrue(client.createCalendar(credentials, "Neu", null) is NextcloudResult.Failure)
    }

    @Test
    fun `the address of a new event lies in its calendar`() = runTest {
        val calendar = plan()

        assertEquals(calendar.href.toString() + "m1.ics", calendar.eventHref("m1").toString())
    }
}
