package io.github.tycho991.kombu.caldavclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Task 2.1 of store-detection: spec caldav-tasks "Store of a task" and "Store link entries". */
class VTodoStoresTest {
    private val clock = Clock.fixed(Instant.parse("2027-03-01T10:00:00Z"), ZoneOffset.UTC)

    private fun lines(todo: VTodo): List<String> =
        todo.toIcs().replace("\r\n ", "").split("\r\n").filter { it.isNotEmpty() }

    private fun again(todo: VTodo): VTodo = checkNotNull(VTodo.parse(todo.toIcs(), clock))

    private fun task(vararg properties: String): VTodo = checkNotNull(
        VTodo.parse(
            (
                listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Other//App//EN", "BEGIN:VTODO", "UID:item-1") +
                    properties + listOf("END:VTODO", "END:VCALENDAR", "")
                ).joinToString("\r\n"),
            clock,
        ),
    )

    @Test
    fun storeOnAnItem() {
        val todo = VTodo.new("item-1", "Milch", clock)
        todo.recordStore("way/456", "Markt am Platz, Hauptstraße 1", GeoPosition(52.52, 13.405))

        val lines = lines(todo)
        assertTrue("X-KOMBU-STORE:way/456" in lines, lines.toString())
        assertTrue("LOCATION:Markt am Platz\\, Hauptstraße 1" in lines, lines.toString())
        assertTrue("GEO:52.52;13.405" in lines, lines.toString())
        val read = again(todo)
        assertEquals("way/456", read.storeId)
        assertEquals("Markt am Platz, Hauptstraße 1", read.location)
        assertEquals(GeoPosition(52.52, 13.405), read.geo)
        assertFalse(read.isStoreLink)
    }

    @Test
    fun clearingTheStore() {
        val todo = task(
            "SUMMARY:Milch",
            "X-KOMBU-STORE:way/456",
            "LOCATION:Markt am Platz",
            "GEO:52.52;13.405",
            "X-OTHER-APP:kept",
            "CATEGORIES:Kühlregal",
        )

        todo.clearStore()

        val lines = lines(again(todo))
        assertTrue(lines.none { it.startsWith("X-KOMBU-STORE") || it.startsWith("LOCATION") || it.startsWith("GEO") })
        assertTrue("X-OTHER-APP:kept" in lines, lines.toString())
        assertTrue("CATEGORIES:Kühlregal" in lines, lines.toString())
        assertTrue("SUMMARY:Milch" in lines, lines.toString())
    }

    @Test
    fun aLocationOfAnotherAppIsKept() {
        val todo = task("SUMMARY:Milch", "LOCATION:Wochenmarkt", "GEO:52.5;13.4")

        todo.clearStore()

        assertEquals("Wochenmarkt", todo.location)
        assertEquals(GeoPosition(52.5, 13.4), todo.geo)
    }

    @Test
    fun unreadableIdentity() {
        val todo = task("SUMMARY:Milch", "X-KOMBU-STORE:somewhere")

        assertNull(todo.storeId)
        todo.quantity = "2"
        assertTrue("X-KOMBU-STORE:somewhere" in lines(again(todo)))
        assertThrows<IllegalArgumentException> { todo.storeId = "somewhere" }
        assertFalse(todo.storeRecordable)
    }

    @Test
    fun clearingKeepsAnUnreadableStore() {
        val todo = task("SUMMARY:Milch", "X-KOMBU-STORE:somewhere", "LOCATION:Wochenmarkt")

        todo.clearStore()

        val lines = lines(again(todo))
        assertTrue("X-KOMBU-STORE:somewhere" in lines, lines.toString())
        assertTrue("LOCATION:Wochenmarkt" in lines, lines.toString())
    }

    @Test
    fun aStoreIsRecordedOnlyWhereNoOtherLocationIs() {
        assertTrue(task("SUMMARY:Milch").storeRecordable)
        assertTrue(task("SUMMARY:Milch", "X-KOMBU-STORE:way/456", "LOCATION:Markt am Platz").storeRecordable)
        assertFalse(task("SUMMARY:Milch", "LOCATION:Wochenmarkt").storeRecordable)
        assertFalse(task("SUMMARY:Milch", "GEO:52.5;13.4").storeRecordable)
    }

    @Test
    fun storeLink() {
        val todo = VTodo.new("link-1", "Markt am Platz", clock)
        todo.recordStore("way/456", "Markt am Platz, Hauptstraße 1", GeoPosition(52.52, 13.405))
        todo.isStoreLink = true
        todo.storeRadius = 60
        todo.complete()

        val lines = lines(todo)
        assertTrue("X-KOMBU-STORE-LINK:1" in lines, lines.toString())
        assertTrue("X-KOMBU-STORE-RADIUS:60" in lines, lines.toString())
        assertTrue("STATUS:COMPLETED" in lines, lines.toString())
        val read = again(todo)
        assertTrue(read.isStoreLink)
        assertEquals(60, read.storeRadius)
        assertEquals("way/456", read.storeId)
    }

    @Test
    fun anItemIsNoLink() {
        val todo = task("SUMMARY:Milch", "STATUS:COMPLETED", "X-KOMBU-STORE:way/456")

        assertFalse(todo.isStoreLink)
        assertEquals("way/456", todo.storeId)
    }

    @Test
    fun clearingTheLinkMarkerAndRadius() {
        val todo = task("SUMMARY:Markt", "X-KOMBU-STORE-LINK:1", "X-KOMBU-STORE-RADIUS:60", "X-KOMBU-STORE:node/1")

        todo.isStoreLink = false
        todo.storeRadius = null
        todo.storeId = null

        val lines = lines(again(todo))
        assertTrue(lines.none { it.startsWith("X-KOMBU-STORE") }, lines.toString())
    }

    @Test
    fun unreadableRadius() {
        assertNull(task("X-KOMBU-STORE-RADIUS:wide").storeRadius)
        assertNull(task("X-KOMBU-STORE-RADIUS:0").storeRadius)
        assertNull(task("SUMMARY:x").storeRadius)
        assertThrows<IllegalArgumentException> { task("SUMMARY:x").storeRadius = 0 }
    }
}
