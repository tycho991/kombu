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

/**
 * Tasks 1.1, 1.2 and 5.6 of store-order: spec caldav-tasks "Learned order on a store link", task-sync "Learned store
 * orders merge by adding" and store-order "Renaming a category keeps its learned place".
 */
class VTodoAislesTest {
    private val clock = Clock.fixed(Instant.parse("2027-03-01T10:00:00Z"), ZoneOffset.UTC)
    private val later = Clock.fixed(Instant.parse("2027-03-01T10:05:00Z"), ZoneOffset.UTC)

    private fun lines(todo: VTodo): List<String> =
        todo.toIcs().replace("\r\n ", "").split("\r\n").filter { it.isNotEmpty() }

    private fun aisleLines(todo: VTodo): List<String> = lines(todo).filter { it.startsWith("X-KOMBU-STORE-AISLE") }

    private fun copy(todo: VTodo, at: Clock = clock): VTodo = checkNotNull(VTodo.parse(todo.toIcs(), at))

    private fun link(vararg properties: String): VTodo = checkNotNull(
        VTodo.parse(
            (
                listOf(
                    "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Kombu//Kombu//EN", "BEGIN:VTODO", "UID:link-1",
                    "SUMMARY:Markt am Platz", "STATUS:COMPLETED", "X-KOMBU-STORE:way/456", "X-KOMBU-STORE-LINK:1",
                    "LOCATION:Markt am Platz", "SEQUENCE:1",
                ) + properties + listOf("END:VTODO", "END:VCALENDAR", "")
                ).joinToString("\r\n"),
            clock,
        ),
    )

    private fun merged(base: VTodo?, local: VTodo, server: VTodo): VTodo =
        (VTodo.merge(base, local, server) as MergeResult.Merged).task

    @Test
    fun writingTheOrder() {
        val todo = link()
        todo.addToAisle("Kühlregal", 2)
        todo.addToAisle("Kühlregal", 3)

        assertEquals(listOf("X-KOMBU-STORE-AISLE:2 5 Kühlregal"), aisleLines(todo))
        assertEquals(listOf(StoreAisle("Kühlregal", 2, 5)), copy(todo).storeAisles)
        assertEquals("Markt am Platz", todo.summary)
    }

    @Test
    fun readingTheOrder() {
        val todo = link(
            "X-KOMBU-STORE-AISLE:2 5 Kühlregal",
            "X-KOMBU-STORE-AISLE:1 0 Obst & Gemüse",
            "X-KOMBU-STORE-AISLE:oops",
        )

        val aisles = todo.storeAisles.associateBy { it.category }
        assertEquals(2.5, aisles.getValue("Kühlregal").averagePlace)
        assertEquals(0.0, aisles.getValue("Obst & Gemüse").averagePlace)
        assertEquals(2, aisles.size)

        todo.addToAisle("Tiefkühl", 0)
        assertTrue("X-KOMBU-STORE-AISLE:oops" in aisleLines(copy(todo)), aisleLines(todo).toString())
    }

    @Test
    fun linesThatDoNotFitAreSkipped() {
        val todo = link(
            "X-KOMBU-STORE-AISLE:0 0 Leer",
            "X-KOMBU-STORE-AISLE:1 2",
            "X-KOMBU-STORE-AISLE:1 2  ",
            "X-KOMBU-STORE-AISLE:-1 2 Minus",
            "X-KOMBU-STORE-AISLE:1  2 Doppelt",
        )

        assertEquals(emptyList<StoreAisle>(), todo.storeAisles)
        assertNull(StoreAisle("Leer", 0, 0).averagePlace)
    }

    @Test
    fun aCategoryWithSpacesCommaAndSemicolonRoundTrips() {
        val todo = link()
        todo.addToAisle("Brot, Brötchen; Kuchen", 1)

        assertEquals(listOf(StoreAisle("Brot, Brötchen; Kuchen", 1, 1)), copy(todo).storeAisles)
    }

    @Test
    fun aCategoryInOtherCaseIsTheSameLine() {
        val todo = link("X-KOMBU-STORE-AISLE:1 2 Kühlregal")
        todo.addToAisle("kühlregal", 4)

        assertEquals(listOf(StoreAisle("Kühlregal", 2, 6)), todo.storeAisles)
        assertEquals(1, aisleLines(todo).size)
    }

    @Test
    fun addingMarksTheTaskAsChanged() {
        val todo = link()
        todo.addToAisle("Tiefkühl", 0)

        assertTrue("SEQUENCE:2" in lines(todo), lines(todo).toString())
    }

    @Test
    fun wrongArgumentsAreRefused() {
        assertThrows<IllegalArgumentException> { link().addToAisle(" ", 0) }
        assertThrows<IllegalArgumentException> { link().addToAisle("Tiefkühl", -1) }
        assertThrows<IllegalArgumentException> { StoreAisle("Tiefkühl", -1, 0) }
    }

    @Test
    fun twoPhonesInTheSameStore() {
        val base = link("X-KOMBU-STORE-AISLE:2 5 Kühlregal")
        val local = copy(base).apply { addToAisle("Kühlregal", 1) }
        val server = copy(base, later).apply { addToAisle("Kühlregal", 3) }

        val result = merged(base, local, server)

        assertEquals(listOf("X-KOMBU-STORE-AISLE:4 9 Kühlregal"), aisleLines(result))
    }

    @Test
    fun differentCategories() {
        val base = link()
        val local = copy(base).apply { addToAisle("Kühlregal", 0) }
        val server = copy(base, later).apply { addToAisle("Tiefkühl", 0) }

        val result = merged(base, local, server)

        assertEquals(
            setOf(StoreAisle("Kühlregal", 1, 0), StoreAisle("Tiefkühl", 1, 0)),
            result.storeAisles.toSet(),
        )
    }

    @Test
    fun aLocalCountBelowTheBaseTakesNothingAway() {
        val base = link("X-KOMBU-STORE-AISLE:3 6 Kühlregal", "X-KOMBU-STORE-AISLE:1 1 Bäcker")
        val local = link("X-KOMBU-STORE-AISLE:1 1 Kühlregal", "X-KOMBU-STORE-AISLE:1 1 Bäcker").apply {
            addToAisle("Tiefkühl", 2)
        }
        val server = copy(base, later).apply { addToAisle("Kühlregal", 1) }

        val result = merged(base, local, server)

        assertEquals(
            setOf(StoreAisle("Kühlregal", 4, 7), StoreAisle("Bäcker", 1, 1), StoreAisle("Tiefkühl", 1, 2)),
            result.storeAisles.toSet(),
        )
    }

    @Test
    fun unreadableLinesComeFromTheServerOnly() {
        val base = link()
        val local = link("X-KOMBU-STORE-AISLE:hier").apply { addToAisle("Kühlregal", 0) }
        val server = link("X-KOMBU-STORE-AISLE:dort").apply { addToAisle("Kühlregal", 2) }

        val lines = aisleLines(merged(base, local, server))

        assertEquals(setOf("X-KOMBU-STORE-AISLE:dort", "X-KOMBU-STORE-AISLE:2 2 Kühlregal"), lines.toSet())
    }

    @Test
    fun withoutBaseBothSidesAddUp() {
        val local = link("X-KOMBU-STORE-AISLE:1 0 Kühlregal")
        val server = link("X-KOMBU-STORE-AISLE:1 2 kühlregal")

        assertEquals(listOf(StoreAisle("kühlregal", 2, 2)), merged(null, local, server).storeAisles)
    }

    @Test
    fun aNameChangedOnBothSidesStillCollides() {
        val base = link("X-KOMBU-STORE-AISLE:2 5 Kühlregal")
        val local = copy(base).apply {
            addToAisle("Kühlregal", 1)
            location = "Markt am Platz, Hauptstraße 1"
        }
        val server = copy(base, later).apply {
            addToAisle("Kühlregal", 3)
            location = "Markt am Platz, Hauptstraße 2"
        }

        val result = VTodo.merge(base, local, server)

        assertEquals(MergeResult.Collision(setOf("LOCATION")), result)
    }

    @Test
    fun anOrderChangedOnOneSideIsTaken() {
        val base = link("X-KOMBU-STORE-AISLE:2 5 Kühlregal")
        val local = copy(base).apply { addToAisle("Kühlregal", 1) }
        val server = copy(base, later).apply { location = "Markt am Platz, Hauptstraße 1" }

        val result = merged(base, local, server)

        assertEquals(listOf("X-KOMBU-STORE-AISLE:3 6 Kühlregal"), aisleLines(result))
        assertEquals("Markt am Platz, Hauptstraße 1", result.location)
    }

    @Test
    fun renamingMovesTheLineAndAddsToAnExistingOne() {
        val todo = link(
            "X-KOMBU-STORE-AISLE:2 5 Kühlregal",
            "X-KOMBU-STORE-AISLE:1 1 kühlregal",
            "X-KOMBU-STORE-AISLE:1 0 Molkerei",
            "X-KOMBU-STORE-AISLE:oops",
        )

        assertTrue(todo.renameAisle("KÜHLREGAL", " Molkerei "))

        assertEquals(
            setOf("X-KOMBU-STORE-AISLE:oops", "X-KOMBU-STORE-AISLE:4 6 Molkerei"),
            aisleLines(todo).toSet(),
        )
        assertTrue("SEQUENCE:2" in lines(todo), lines(todo).toString())
    }

    @Test
    fun renamingToAnotherSpellingAndRemoving() {
        val todo = link("X-KOMBU-STORE-AISLE:2 5 kasse", "X-KOMBU-STORE-AISLE:1 1 Bäcker")

        assertTrue(todo.renameAisle("Kasse", "Kasse"))
        assertEquals(setOf("X-KOMBU-STORE-AISLE:1 1 Bäcker", "X-KOMBU-STORE-AISLE:2 5 Kasse"), aisleLines(todo).toSet())

        assertTrue(todo.renameAisle("bäcker", null))
        assertEquals(listOf("X-KOMBU-STORE-AISLE:2 5 Kasse"), aisleLines(todo))
    }

    @Test
    fun renamingACategoryWithoutLineChangesNothing() {
        val todo = copy(link("X-KOMBU-STORE-AISLE:2 5 Kühlregal"))

        assertFalse(todo.renameAisle("Tiefkühl", "Kühlregal"))

        assertEquals(listOf("X-KOMBU-STORE-AISLE:2 5 Kühlregal"), aisleLines(todo))
        assertTrue("SEQUENCE:1" in lines(todo), lines(todo).toString())
    }

    @Test
    fun aRenameHereDropsTheOldLineLearnedElsewhere() {
        val base = link("X-KOMBU-STORE-AISLE:2 5 Kühlregal", "X-KOMBU-STORE-AISLE:1 1 Bäcker")
        val local = copy(base).apply { renameAisle("Kühlregal", "Molkerei") }
        val server = copy(base, later).apply {
            addToAisle("Kühlregal", 3)
            addToAisle("Bäcker", 0)
        }

        val result = merged(base, local, server)

        assertEquals(
            setOf(StoreAisle("Bäcker", 2, 1), StoreAisle("Molkerei", 2, 5)),
            result.storeAisles.toSet(),
        )
    }
}
