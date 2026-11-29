package io.github.tycho991.kombu.recipeimport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.random.Random

/** Task 1.2 of recipe-share-import: text without a recipe card (spec "Text without a recipe card", design D4). */
class RecipeImportFallbackTest {
    @Test
    fun `a plain answer yields name description ingredients and steps`() {
        val imported = RecipeImport.parse(
            """
            Pfannkuchen
            Ein schnelles Frühstück für zwei.
            250 g Mehl
            2 Eier
            1. Alles verrühren.
            2. Ausbacken. ⏱ 3 Min.
            """.trimIndent(),
        )
        val values = imported.values

        assertEquals("Pfannkuchen", values.name)
        assertEquals("Ein schnelles Frühstück für zwei.", values.description)
        assertEquals(listOf("250 g Mehl", "2 Eier"), values.ingredients)
        assertEquals(listOf("Alles verrühren.", "Ausbacken. (3 Min.)"), values.steps)
        assertEquals(setOf(ImportNote.SERVINGS_MISSING), imported.notes)
    }

    @Test
    fun `bullets mark ingredients, continued lines join their step, and lines between are dropped`() {
        val values = RecipeImport.parse(
            "Salat\n\n• Kopfsalat\n• Öl\nDazu passt Brot.\n1. Waschen.\nGut abtropfen lassen.\n⏱ 2 Min.",
        ).values

        assertEquals(listOf("Kopfsalat", "Öl"), values.ingredients)
        assertEquals(listOf("Waschen. Gut abtropfen lassen. (2 Min.)"), values.steps)
        assertNull(values.description)
    }

    @ParameterizedTest
    @CsvSource(
        "'Ein Gericht für 4 Personen.', 4",
        "'Reicht für 3 Portionen.', 3",
        "'Ergibt 6 Portionen.', 6",
        "'Genug für 2 Personen', 2",
        "'Serves 4.', 4",
        "'Makes 8 servings.', 8",
        "'A dish for 5 people.', 5",
        "'Enough for 2 persons.', 2",
    )
    fun `servings come from a phrase anywhere in the text`(sentence: String, servings: Int) {
        val imported = RecipeImport.parse("Eintopf\n$sentence\n500 g Kartoffeln\n1. Kochen.")

        assertEquals(servings, imported.values.servings)
        assertTrue(ImportNote.SERVINGS_MISSING !in imported.notes)
    }

    @Test
    fun `a card without servings in its metadata also uses a phrase`() {
        val values = RecipeImport.parse(
            "Suppe\n\n[Kategorie: Suppe] Für 4 Personen.\n\nZUTATEN\n• 1 kg Kartoffeln",
        ).values

        assertEquals(4, values.servings)
    }

    @Test
    fun `a single sentence becomes the name and little is found`() {
        val imported = RecipeImport.parse("Schau dir mal dieses Rezept an!")

        assertEquals("Schau dir mal dieses Rezept an!", imported.values.name)
        assertTrue(imported.values.ingredients.isEmpty() && imported.values.steps.isEmpty())
        assertEquals(setOf(ImportNote.SERVINGS_MISSING, ImportNote.LITTLE_FOUND), imported.notes)
    }

    @Test
    fun `empty text yields an empty draft`() {
        for (text in listOf("", "   ", "\n\n")) {
            val imported = RecipeImport.parse(text)
            assertNull(imported.values.name)
            assertTrue(ImportNote.LITTLE_FOUND in imported.notes)
        }
    }

    @Test
    fun `windows line endings are read too`() {
        val values = RecipeImport.parse("Brot\r\nZUTATEN\r\n• 500 g Mehl\r\nSCHRITTE\r\n1. Backen.\r").values

        assertEquals(listOf("500 g Mehl"), values.ingredients)
        assertEquals(listOf("Backen."), values.steps)
    }

    @Test
    fun `random text never throws`() {
        val random = Random(5)
        val alphabet = "ab 12\n•-*–[]·:⏱.)ZUTATENSCHRITTEnotes"
        repeat(3_000) {
            val text = String(CharArray(random.nextInt(0, 80)) { alphabet[random.nextInt(alphabet.length)] })
            RecipeImport.parse(text)
        }
    }
}
