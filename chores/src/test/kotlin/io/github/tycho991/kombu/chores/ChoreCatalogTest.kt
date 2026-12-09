package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Locale

/** Task 1.4 of household-chores: the starter catalog (spec chore-catalog). */
class ChoreCatalogTest {
    private val english = ChoreCatalog.load(ChoreLanguage.ENGLISH)
    private val german = ChoreCatalog.load(ChoreLanguage.GERMAN)

    @Test
    fun germanAppLanguage() {
        assertEquals(ChoreLanguage.GERMAN, ChoreLanguage.of(Locale.GERMANY))
        assertTrue(german.rooms.map { it.name }.containsAll(listOf("Küche", "Bad")))
    }

    @Test
    fun anotherAppLanguage() {
        assertEquals(ChoreLanguage.ENGLISH, ChoreLanguage.of(Locale.FRENCH))
        assertTrue(english.rooms.map { it.name }.containsAll(listOf("Kitchen", "Bathroom")))
    }

    @Test
    fun everyChoreHasARoomAnIntervalAndAnEffort() {
        listOf(english, german).forEach { catalog ->
            assertTrue(catalog.rooms.size >= MIN_ROOMS, "${catalog.language} rooms")
            catalog.rooms.forEach { room ->
                assertTrue(room.chores.size >= MIN_CHORES, "${room.name} chores")
                room.chores.forEach { chore ->
                    assertEquals(room.name, chore.room)
                    assertTrue(chore.name.isNotBlank())
                    assertTrue(chore.interval.count >= 1)
                }
            }
        }
    }

    @Test
    fun bothCatalogsHaveTheSameShape() {
        assertEquals(english.rooms.size, german.rooms.size)
        english.rooms.zip(german.rooms).forEach { (en, de) ->
            assertEquals(
                en.chores.map { it.interval to it.effort },
                de.chores.map { it.interval to it.effort },
                en.name,
            )
        }
    }

    @Test
    fun matchingWords() {
        assertEquals(listOf("Wipe the hob"), english.find("wipe ho").map { it.name })
        assertEquals(listOf("Herd abwischen"), german.find("HERD").map { it.name })
    }

    @Test
    fun resultsAreSortedByName() {
        val names = english.find("clean").map { it.name }
        assertEquals(names.sorted(), names)
        assertTrue(names.size > 1)
    }

    @Test
    fun alreadyInTheList() {
        assertTrue(english.find("hob", existing = listOf(" wipe the hob")).isEmpty())
    }

    @Test
    fun nothingTypedFindsNothing() {
        assertTrue(english.find("  ").isEmpty())
        assertTrue(english.find("xyz").isEmpty())
    }

    @Test
    fun malformedFilesNameTheLine() {
        mapOf(
            "Wipe | P1D | 1" to "Line 1: chore before the first room",
            "[ ]" to "Line 1: malformed room header",
            "[A]\n[a]" to "Line 2: room a twice",
            "[A]\nWipe | P1D" to "Line 2: expected name | interval | effort",
            "[A]\n | P1D | 1" to "Line 2: empty name",
            "[A]\nWipe | P1D | 1\nwipe | P1D | 1" to "Line 3: chore wipe twice",
            "[A]\nWipe | daily | 1" to "Line 2: bad interval",
            "[A]\nWipe | P1D | 4" to "Line 2: bad effort",
            "# only a comment" to "The catalog has no room",
            "[A]\n[B]\nWipe | P1D | 1" to "Room A has no chore",
        ).forEach { (text, message) ->
            val error = assertThrows<IllegalArgumentException> { ChoreCatalog.parse(ChoreLanguage.ENGLISH, text) }
            assertEquals(message, error.message, text)
        }
    }

    private companion object {
        const val MIN_ROOMS = 8
        const val MIN_CHORES = 5
    }
}
