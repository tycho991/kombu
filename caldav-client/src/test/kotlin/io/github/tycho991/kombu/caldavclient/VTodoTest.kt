package io.github.tycho991.kombu.caldavclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Task 2.2 of caldav-client: tasks are read and written with ical4j, keeping everything Kombu does not use. */
class VTodoTest {
    private val now = Instant.parse("2026-11-29T10:15:30.500Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val stamp = "20261129T101530Z"

    private fun fixture(name: String): String = checkNotNull(javaClass.getResource("/vtodo/$name")) { name }.readText()

    /** The content lines of an iCalendar object, unfolded. */
    private fun lines(ics: String): List<String> =
        ics.replace("\r\n ", "").replace("\r\n\t", "").split("\r\n").filter { it.isNotEmpty() }

    /**
     * A line in the canonical form ical4j writes, which means the same (RFC 5545): the parts of a recurrence rule
     * in a fixed order, and quotes only around parameter values that need them.
     */
    private fun canonical(line: String): String = when {
        line.startsWith("RRULE:") -> "RRULE:" + line.removePrefix("RRULE:").split(';').sorted().joinToString(";")
        else -> line.replace(Regex("""="([^":;,]*)"""")) { "=" + it.groupValues[1] }
    }

    /** The unfolded lines of [ics] in canonical form. */
    private fun canonicalLines(ics: String): List<String> = lines(ics).map(::canonical)

    private fun name(line: String): String = line.substringBefore(':').substringBefore(';')

    /** The lines of [ics] except those of the properties [names], as written per component. */
    private fun linesWithout(ics: String, vararg names: String): List<String> =
        canonicalLines(ics).filterNot { name(it) in names }

    private fun read(name: String): VTodo = checkNotNull(VTodo.parse(fixture(name), clock))

    // Round trips

    @ParameterizedTest
    @ValueSource(strings = ["nextcloud-tasks.ics", "tasks-org.ics", "thunderbird.ics"])
    fun `a task read and written unchanged keeps every line`(name: String) {
        val original = fixture(name)

        assertEquals(canonicalLines(original), canonicalLines(read(name).toIcs()))
    }

    @ParameterizedTest
    @ValueSource(strings = ["nextcloud-tasks.ics", "tasks-org.ics", "thunderbird.ics"])
    fun `completing a task changes only the status lines`(name: String) {
        val original = fixture(name)
        val task = read(name)

        task.complete()
        val written = task.toIcs()

        val touched = arrayOf("STATUS", "COMPLETED", "PERCENT-COMPLETE", "LAST-MODIFIED", "DTSTAMP", "SEQUENCE")
        assertEquals(
            linesWithout(original, *touched).filterNot { it.startsWith("RECURRENCE-ID") },
            linesWithout(written, *touched).filterNot { it.startsWith("RECURRENCE-ID") },
        )
        val again = checkNotNull(VTodo.parse(written))
        assertEquals(TaskStatus.COMPLETED, again.status)
        assertEquals(now.minusMillis(500), again.completed)
        assertEquals(now.minusMillis(500), again.lastModified)
        assertTrue(lines(written).contains("PERCENT-COMPLETE:100"))
    }

    @Test
    fun `unknown properties, reminders and priorities survive a change`() {
        val task = read("tasks-org.ics")

        task.complete()
        val written = lines(task.toIcs())

        assertTrue(written.contains("PRIORITY:9"))
        assertTrue(written.contains("X-TASKS-ORG-ORDER:5"))
        assertTrue(written.contains("TRIGGER;RELATED=END:PT0S"))
        assertTrue(written.contains("DUE;VALUE=DATE:20261105"))
        assertTrue(written.contains("SEQUENCE:4"))
        assertTrue(written.contains("DTSTAMP:$stamp"))
    }

    @Test
    fun `the master of a recurring task is edited and its override kept`() {
        val task = read("thunderbird.ics")

        task.summary = "Wasserfilter wechseln"
        val written = lines(task.toIcs())

        assertTrue(written.contains("SUMMARY:Wasserfilter wechseln"))
        assertTrue(written.contains("SUMMARY:Wasserfilter tauschen (verschoben)"))
        assertTrue(written.contains("LAST-MODIFIED:20261104T071500Z"))
        assertTrue(written.contains("X-MOZ-LASTACK:20261104T071000Z"))
        assertEquals(1, written.count { it.startsWith("BEGIN:VTIMEZONE") })
    }

    @Test
    fun `an override listed before its master does not become the task`() {
        val original = fixture("thunderbird.ics")
        val master = original.substringAfter("END:VTIMEZONE\r\n").substringBefore("END:VTODO\r\n") + "END:VTODO\r\n"
        val swapped = original.replace(master, "").replace("END:VCALENDAR", master + "END:VCALENDAR")

        assertEquals("Wasserfilter tauschen", VTodo.parse(swapped)?.summary)
    }

    // Accessors

    @Test
    fun `the accessors read the task's fields`() {
        val nextcloud = read("nextcloud-tasks.ics")
        val tasksOrg = read("tasks-org.ics")

        assertEquals("5c1f0a52-9a7e-4d2b-8a43-0f3e6b1d2c11", nextcloud.uid)
        assertEquals("Hafermilch", nextcloud.summary)
        assertEquals(listOf("Kühlregal"), nextcloud.categories)
        assertEquals(TaskStatus.NEEDS_ACTION, nextcloud.status)
        assertNull(nextcloud.completed)
        assertNull(nextcloud.location)
        assertNull(nextcloud.geo)
        assertEquals(Instant.parse("2026-11-01T08:00:00Z"), nextcloud.created)
        assertEquals(Instant.parse("2026-11-02T09:00:00Z"), nextcloud.lastModified)
        assertEquals(listOf("Bäcker", "Frühstück", "Wochenende"), tasksOrg.categories)
        assertEquals(TaskStatus.IN_PROCESS, tasksOrg.status)
        assertEquals("Markt", tasksOrg.location)
        assertEquals(GeoPosition(48.137154, 11.576124), tasksOrg.geo)
    }

    @Test
    fun `setting a field replaces only that property`() {
        val task = read("tasks-org.ics")

        task.summary = "Vollkornbrot"
        task.categories = listOf("Bäcker", "Brot, frisch")
        task.location = "Bäckerei am Eck"
        task.geo = GeoPosition(48.1, 11.5)
        val again = checkNotNull(VTodo.parse(task.toIcs()))

        assertEquals("Vollkornbrot", again.summary)
        assertEquals(listOf("Bäcker", "Brot, frisch"), again.categories)
        assertEquals("Bäckerei am Eck", again.location)
        assertEquals(GeoPosition(48.1, 11.5), again.geo)
        assertEquals(1, lines(task.toIcs()).count { it.startsWith("CATEGORIES") })
        assertTrue(lines(task.toIcs()).contains("SEQUENCE:7"))
    }

    @Test
    fun `clearing a field removes its property`() {
        val task = read("tasks-org.ics")

        task.summary = null
        task.categories = emptyList()
        task.location = null
        task.geo = null
        val names = lines(task.toIcs()).map(::name)

        assertTrue(names.none { it in setOf("SUMMARY", "CATEGORIES", "LOCATION", "GEO") })
        assertNull(task.summary)
        assertEquals(emptyList<String>(), task.categories)
    }

    @Test
    fun `the quantity is its own property next to the summary`() {
        val task = checkNotNull(VTodo.parse(VTodo.new("mehl", "Mehl", clock).toIcs()))
        assertNull(task.quantity)

        task.quantity = "500 g"
        val written = lines(task.toIcs())
        val again = checkNotNull(VTodo.parse(task.toIcs()))

        assertTrue(written.contains("X-KOMBU-QUANTITY:500 g"))
        assertTrue(written.contains("SUMMARY:Mehl"))
        assertEquals("500 g", again.quantity)
        assertEquals("Mehl", again.summary)
    }

    @Test
    fun `clearing the quantity removes only its property`() {
        val task = read("tasks-org.ics").apply { quantity = "2" }
        val before = linesWithout(task.toIcs(), "X-KOMBU-QUANTITY", "DTSTAMP", "LAST-MODIFIED", "SEQUENCE")

        task.quantity = null
        val written = task.toIcs()

        assertTrue(lines(written).none { name(it) == "X-KOMBU-QUANTITY" })
        assertEquals(before, linesWithout(written, "DTSTAMP", "LAST-MODIFIED", "SEQUENCE"))
        assertTrue(lines(written).contains("X-TASKS-ORG-ORDER:5"))
        assertNull(task.quantity)
    }

    @Test
    fun `a quantity written by another Kombu survives a change`() {
        val task = read("tasks-org.ics").apply { quantity = "1.5 l" }
        val again = checkNotNull(VTodo.parse(task.toIcs(), clock))

        again.complete()

        assertEquals("1.5 l", checkNotNull(VTodo.parse(again.toIcs())).quantity)
    }

    @Test
    fun `statuses of other apps and missing statuses are told apart`() {
        val base = fixture("nextcloud-tasks.ics")

        assertEquals(TaskStatus.OTHER, VTodo.parse(base.replace("STATUS:NEEDS-ACTION", "STATUS:X-WAITING"))?.status)
        assertEquals(TaskStatus.CANCELLED, VTodo.parse(base.replace("STATUS:NEEDS-ACTION", "STATUS:cancelled"))?.status)
        assertNull(VTodo.parse(base.replace("STATUS:NEEDS-ACTION\r\n", ""))?.status)
    }

    // New tasks, completing and reopening

    @Test
    fun `a new task is a valid calendar with one VTODO`() {
        val task = VTodo.new("kombu-1", "Milch", clock)
        task.categories = listOf("Kühlregal")

        val written = lines(task.toIcs())

        assertEquals("BEGIN:VCALENDAR", written.first())
        assertTrue(written.contains("PRODID:-//Kombu//Kombu//EN"))
        assertTrue(written.contains("VERSION:2.0"))
        assertEquals(1, written.count { it == "BEGIN:VTODO" })
        assertTrue(written.contains("UID:kombu-1"))
        assertTrue(written.contains("SUMMARY:Milch"))
        assertTrue(written.contains("CATEGORIES:Kühlregal"))
        assertTrue(written.contains("CREATED:$stamp"))
        assertTrue(written.contains("DTSTAMP:$stamp"))
        assertTrue(written.none { it.startsWith("SEQUENCE") })
        assertEquals(now.minusMillis(500), VTodo.parse(task.toIcs())?.created)
    }

    @Test
    fun `completing and reopening switch status, completion and percentage`() {
        val task = VTodo.new("kombu-2", "Eier", clock)
        val doneAt = Instant.parse("2026-11-29T11:00:00.250Z")

        task.complete(doneAt)
        val done = lines(task.toIcs())
        task.reopen()
        val open = lines(task.toIcs())

        assertTrue(done.containsAll(listOf("STATUS:COMPLETED", "COMPLETED:20261129T110000Z", "PERCENT-COMPLETE:100")))
        assertTrue(open.containsAll(listOf("STATUS:NEEDS-ACTION", "PERCENT-COMPLETE:0")))
        assertTrue(open.none { it.startsWith("COMPLETED") })
        assertNull(task.completed)
        assertEquals(TaskStatus.NEEDS_ACTION, task.status)
    }

    @Test
    fun `a completed task gets the time of the clock by default`() {
        val task = VTodo.new("kombu-3", "Butter", clock)

        task.complete()

        assertEquals(now.minusMillis(500), task.completed)
        assertNotNull(task.lastModified)
    }

    // Text that is no task

    @ParameterizedTest
    @ValueSource(
        strings = [
            "",
            "Milch und Brot",
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\nSUMMARY:offen\r\n",
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:1\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n",
        ],
    )
    fun `text that is no iCalendar or holds no VTODO gives no task`(text: String) {
        assertNull(VTodo.parse(text))
    }
}
