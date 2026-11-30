package io.github.tycho991.kombu.caldavclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Task 1.1 of task-sync: two versions of a task are merged property by property (design D7). */
class VTodoMergeTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-30T09:00:00Z"), ZoneOffset.UTC)
    private val later = Clock.fixed(Instant.parse("2026-11-30T09:05:00Z"), ZoneOffset.UTC)

    private fun fixture(name: String): String = checkNotNull(javaClass.getResource("/vtodo/$name")).readText()

    private fun read(name: String, at: Clock = clock): VTodo = checkNotNull(VTodo.parse(fixture(name), at))

    private fun copy(todo: VTodo, at: Clock = clock): VTodo = checkNotNull(VTodo.parse(todo.toIcs(), at))

    private fun merged(result: MergeResult): VTodo = (result as MergeResult.Merged).task

    private fun lines(todo: VTodo): List<String> = todo.toIcs().replace("\r\n ", "").split("\r\n")

    /** The Nextcloud fixture with [old] replaced by [new]. */
    private fun edited(old: String, new: String): VTodo =
        checkNotNull(VTodo.parse(fixture("nextcloud-tasks.ics").replace(old, new)))

    private fun withAlarm(trigger: String): VTodo =
        edited("END:VTODO", "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:$trigger\r\nEND:VALARM\r\nEND:VTODO")

    @Test
    fun `changes to different properties are both kept`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { complete(Instant.parse("2026-11-30T08:00:00Z")) }
        val server = copy(base, later).apply { summary = "Sojamilch" }

        val result = merged(VTodo.merge(base, local, server))

        assertEquals("Sojamilch", result.summary)
        assertEquals(TaskStatus.COMPLETED, result.status)
        assertEquals(Instant.parse("2026-11-30T08:00:00Z"), result.completed)
        assertTrue(lines(result).contains("PERCENT-COMPLETE:100"))
        assertEquals(listOf("Kühlregal"), result.categories)
    }

    @Test
    fun `the same change on both sides is no collision`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { complete(Instant.parse("2026-11-30T08:00:00Z")) }
        val server = copy(base).apply { complete(Instant.parse("2026-11-30T08:00:00Z")) }

        val result = merged(VTodo.merge(base, local, server))

        assertEquals(TaskStatus.COMPLETED, result.status)
        assertTrue(result.sameContent(local))
    }

    @Test
    fun `ticking off at different times on both sides is the same change`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { complete(Instant.parse("2026-11-30T08:00:00Z")) }
        val server = copy(base).apply {
            complete(Instant.parse("2026-11-30T08:30:00Z"))
            summary = "Sojamilch"
        }

        val result = merged(VTodo.merge(base, local, server))

        assertEquals(Instant.parse("2026-11-30T08:30:00Z"), result.completed)
        assertEquals("Sojamilch", result.summary)
        assertTrue(local.sameContent(copy(base).apply { complete(Instant.parse("2026-11-30T09:00:00Z")) }))
    }

    @Test
    fun `different summaries and categories collide`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply {
            summary = "Vollmilch"
            categories = listOf("Kühlregal", "Bio")
        }
        val server = copy(base).apply {
            summary = "Sojamilch"
            categories = listOf("Getränke")
        }

        val result = VTodo.merge(base, local, server)

        assertEquals(MergeResult.Collision(setOf("SUMMARY", "CATEGORIES")), result)
    }

    @Test
    fun `a quantity set here merges with ticking off there`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { quantity = "2" }
        val server = copy(base, later).apply { complete(Instant.parse("2026-11-30T09:05:00Z")) }

        val result = merged(VTodo.merge(base, local, server))

        assertEquals("2", result.quantity)
        assertEquals(TaskStatus.COMPLETED, result.status)
    }

    @Test
    fun `different quantities on both sides collide`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { quantity = "2" }
        val server = copy(base).apply { quantity = "3" }

        assertEquals(MergeResult.Collision(setOf("X-KOMBU-QUANTITY")), VTodo.merge(base, local, server))
    }

    @Test
    fun `completion is one unit against a percentage set elsewhere`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { complete() }
        val server = edited("PERCENT-COMPLETE:0", "PERCENT-COMPLETE:50")

        assertEquals(MergeResult.Collision(setOf(MergeResult.COMPLETION)), VTodo.merge(base, local, server))
    }

    @Test
    fun `a reminder added on the server survives completing here`() {
        val base = read("nextcloud-tasks.ics")
        val local = copy(base).apply { complete() }
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT10M\r\nDESCRIPTION:Milch\r\nEND:VALARM\r\nEND:VTODO"
        val server = checkNotNull(VTodo.parse(fixture("nextcloud-tasks.ics").replace("END:VTODO", alarm)))

        val result = merged(VTodo.merge(base, local, server))

        assertTrue(lines(result).contains("TRIGGER:-PT10M"))
        assertEquals(TaskStatus.COMPLETED, result.status)
    }

    @Test
    fun `a reminder added here survives a rename there`() {
        val text = fixture("nextcloud-tasks.ics")
        val base = checkNotNull(VTodo.parse(text))
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT5M\r\nEND:VALARM\r\nEND:VTODO"
        val local = checkNotNull(VTodo.parse(text.replace("END:VTODO", alarm)))
        val server = copy(base).apply { summary = "Sojamilch" }

        val result = merged(VTodo.merge(base, local, server))

        assertEquals("Sojamilch", result.summary)
        assertTrue(lines(result).contains("TRIGGER:-PT5M"))
    }

    @Test
    fun `different reminders on both sides collide as the rest of the object`() {
        val text = fixture("nextcloud-tasks.ics")
        val base = checkNotNull(VTodo.parse(text))
        val local = withAlarm("-PT5M")
        val server = withAlarm("-PT9M")

        assertEquals(MergeResult.Collision(setOf(MergeResult.REST)), VTodo.merge(base, local, server))
    }

    @Test
    fun `recurrence overrides stay untouched`() {
        val base = read("thunderbird.ics")
        val local = copy(base).apply { complete() }
        val server = copy(base).apply { categories = listOf("Küche") }

        val result = merged(VTodo.merge(base, local, server))

        assertTrue(lines(result).contains("SUMMARY:Wasserfilter tauschen (verschoben)"))
        assertTrue(lines(result).contains("RECURRENCE-ID;TZID=Europe/Berlin:20261114T090000"))
        assertEquals(listOf("Küche"), result.categories)
        assertEquals(TaskStatus.COMPLETED, result.status)
    }

    @Test
    fun `stamps are ignored and the sequence moves past both sides`() {
        val base = read("tasks-org.ics")
        val local = copy(base).apply { summary = "Brot" } // SEQUENCE 4, new stamps
        val server = copy(base, later).apply {
            location = "Bäcker"
            location = "Bäckerei"
        } // SEQUENCE 5

        val result = merged(VTodo.merge(base, local, server))

        assertTrue(lines(result).contains("SEQUENCE:6"))
        assertTrue(lines(result).contains("LOCATION:Bäckerei"))
        assertTrue(lines(result).contains("LAST-MODIFIED:20261130T090000Z"))
        assertTrue(copy(base, later).sameContent(base))
    }

    @Test
    fun `a task created on both sides merges only identical content`() {
        val local = VTodo.new("kombu-1", "Milch", clock)
        val same = copy(local, later)
        val other = VTodo.new("kombu-1", "Brot", clock)

        assertTrue(VTodo.merge(null, local, same) is MergeResult.Merged)
        assertEquals(MergeResult.Collision(setOf("SUMMARY")), VTodo.merge(null, local, other))
    }

    @Test
    fun `a removed property counts as a change`() {
        val base = read("tasks-org.ics")
        val local = copy(base).apply { location = null }
        val server = copy(base).apply { summary = "Brötchen" }

        val result = merged(VTodo.merge(base, local, server))

        assertNull(result.location)
        assertEquals("Brötchen", result.summary)
        assertNull(merged(VTodo.merge(base, local, copy(base))).location)
    }

    @Test
    fun `content compares by units, not by writer order`() {
        val base = read("nextcloud-tasks.ics")
        val reordered = checkNotNull(
            VTodo.parse(
                fixture("nextcloud-tasks.ics")
                    .replace("PRIORITY:5\r\nSTATUS:NEEDS-ACTION\r\n", "STATUS:NEEDS-ACTION\r\nPRIORITY:5\r\n"),
            ),
        )

        assertTrue(base.sameContent(reordered))
        assertFalse(base.sameContent(copy(base).apply { summary = "Reismilch" }))
    }
}
