package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.cookbookclient.RecipeTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Task 1.1 of recipe-share-import: recipe cards (spec "Recipe card", "Metadata line", "Ingredient lines from a card",
 * "Steps from a card"). The cards are invented, shaped like the cards the household's assistant shares.
 */
class RecipeImportCardTest {
    private val germanCard = """
        Ofenlachs mit Kräuterkruste

        [Portionen: 2 · Kategorie: Hauptgericht · Stichwörter: skandinavisch, lachs, fisch · Vorbereitung: 10 Min. · Zubereitung: 18 Min. · Gesamt: 1h, 5 Min.] Saftiger Lachs unter einer Kruste aus Kräutern und Bröseln. Schnell und alltagstauglich.

        ZUTATEN
        • 400 g Lachsfilets (ca. 2 Stück), ohne Haut
        • 3 g Salz (½ TL)
        • 20 g Petersilie, fein gehackt
        • 15 g Semmelbrösel
        • 10 g Butter, weich, für die Kruste

        SCHRITTE
        1. Den Ofen auf 200 °C Umluft vorheizen. ⏱ 5 Min.
        2. 400 g Lachsfilets (ca. 2 Stück), ohne Haut mit 3 g Salz (½ TL) würzen.
        3. 20 g Petersilie, fein gehackt, 15 g Semmelbrösel und 10 g Butter, weich, für die Kruste verkneten und auf den Lachs drücken.
        4. Im Ofen garen, bis die Kruste goldbraun ist. ⏱ 15 Min.

        NOTIZEN
        Dazu passen Ofenkartoffeln.
    """.trimIndent()

    private val englishCard = """
        Lemon Barley Salad

        [Servings: 4 · Category: Salad · Keywords: vegetarian, barley · Prep: 15 Min. · Cook: 25 Min. · Total: 40 Min.] A bright salad with chewy barley.

        INGREDIENTS
        - 200 g pearl barley
        - 1000 g water, for cooking

        STEPS
        1) Cook 200 g pearl barley in 1000 g water, for cooking until tender. ⏱ 25 Min.
        2) Drain and let cool.

        NOTES
        Keeps for two days.
    """.trimIndent()

    @Nested
    inner class Cards {
        @Test
        fun `a German card fills every field and leaves out the notes`() {
            val imported = RecipeImport.parse(germanCard)
            val values = imported.values

            assertEquals("Ofenlachs mit Kräuterkruste", values.name)
            assertEquals(
                "Saftiger Lachs unter einer Kruste aus Kräutern und Bröseln. Schnell und alltagstauglich.",
                values.description,
            )
            assertEquals(2, values.servings)
            assertEquals("Hauptgericht", values.category)
            assertEquals(listOf("skandinavisch", "lachs", "fisch"), values.keywords)
            assertEquals(RecipeTime.Known(10.minutes), values.prepTime)
            assertEquals(RecipeTime.Known(18.minutes), values.cookTime)
            assertEquals(RecipeTime.Known(1.hours + 5.minutes), values.totalTime)
            assertEquals(
                listOf(
                    "400 g Lachsfilets (ca. 2 Stück), ohne Haut",
                    "3 g Salz (½ TL)",
                    "20 g Petersilie, fein gehackt",
                    "15 g Semmelbrösel",
                    "10 g Butter, weich, für die Kruste",
                ),
                values.ingredients,
            )
            assertEquals(4, values.steps.size)
            assertEquals("Den Ofen auf 200 °C Umluft vorheizen. (5 Min.)", values.steps[0])
            assertEquals("Im Ofen garen, bis die Kruste goldbraun ist. (15 Min.)", values.steps[3])
            assertTrue(values.steps.none { "Ofenkartoffeln" in it })
            assertEquals(setOf(ImportNote.NOTES_LEFT_OUT), imported.notes)
        }

        @Test
        fun `an English card is read the same way`() {
            val imported = RecipeImport.parse(englishCard)
            val values = imported.values

            assertEquals("Lemon Barley Salad", values.name)
            assertEquals("A bright salad with chewy barley.", values.description)
            assertEquals(4, values.servings)
            assertEquals("Salad", values.category)
            assertEquals(listOf("vegetarian", "barley"), values.keywords)
            assertEquals(RecipeTime.Known(40.minutes), values.totalTime)
            assertEquals(listOf("200 g pearl barley", "1000 g water, for cooking"), values.ingredients)
            assertEquals(
                listOf(
                    "Cook 200 g pearl barley in 1000 g water, for cooking until tender. (25 Min.)",
                    "Drain and let cool.",
                ),
                values.steps,
            )
            assertEquals(setOf(ImportNote.NOTES_LEFT_OUT), imported.notes)
        }

        @ParameterizedTest
        @ValueSource(strings = ["Zutaten:", "ZUTATEN", "zutaten", "## Zutaten", "**Zutaten:**", "Ingredients:"])
        fun `headings are recognised in any case with a colon and Markdown marks`(heading: String) {
            val values = RecipeImport.parse("Brot\n$heading\n• 500 g Mehl\nSchritte:\n1. Backen.").values

            assertEquals(listOf("500 g Mehl"), values.ingredients)
            assertEquals(listOf("Backen."), values.steps)
        }

        @Test
        fun `a card without notes or with empty notes has no note about them`() {
            val imported = RecipeImport.parse(
                "Brot\n\n[Portionen: 1]\n\nZUTATEN\n• 500 g Mehl\nSCHRITTE\n1. Backen.\nNOTIZEN\n\n",
            )

            assertTrue(imported.notes.isEmpty())
        }

        @Test
        fun `a title in Markdown loses its marks and a description can have several paragraphs`() {
            val values = RecipeImport.parse(
                "# **Brot**\nErster Absatz.\n\nZweiter Absatz.\nZUTATEN\n• 1 kg Mehl",
            ).values

            assertEquals("Brot", values.name)
            assertEquals("Erster Absatz.\n\nZweiter Absatz.", values.description)
        }
    }

    @Nested
    inner class MetadataLine {
        private fun metadata(line: String) = RecipeImport.parse("Test\n\n$line Text.\n\nZUTATEN\n• 1 g Salz").values

        @Test
        fun `times in the timer format are whole minutes of at least one`() {
            val values = metadata("[Vorbereitung: 45 Sek. · Gesamt: 1h, 5 Min.]")

            assertEquals(RecipeTime.Known(1.minutes), values.prepTime)
            assertEquals(RecipeTime.Known(65.minutes), values.totalTime)
            assertNull(values.cookTime)
        }

        @Test
        fun `servings may carry a unit`() {
            assertEquals(12, metadata("[Portionen: 12 Pizzen]").servings)
        }

        @Test
        fun `an unreadable value stays empty and the others are read`() {
            val values = metadata("[Portionen: einige · Kategorie: Backen · Gesamt: lange · Farbe: rot]")

            assertNull(values.servings)
            assertNull(values.totalTime)
            assertEquals("Backen", values.category)
            assertEquals("Text.", values.description)
        }

        @Test
        fun `keywords are trimmed without blanks or duplicates`() {
            assertEquals(listOf("a", "b"), metadata("[Stichwörter: a, , b , a]").keywords)
        }

        @Test
        fun `a description without a bracket keeps its text and an open bracket is not metadata`() {
            assertEquals("[ohne Ende Text.", metadata("[ohne Ende").description)
            assertNull(metadata("[ohne Ende").servings)
        }
    }

    @Nested
    inner class Lines {
        @Test
        fun `every kind of bullet is removed and headings are kept`() {
            val values = RecipeImport.parse(
                "Torte\nZUTATEN\n• 100 g Mehl\n- 50 g Zucker\n* 2 Eier\n– 1 Prise Salz\n" +
                    "Für die Creme:\n• 200 g Sahne\n",
            ).values

            assertEquals(
                listOf("100 g Mehl", "50 g Zucker", "2 Eier", "1 Prise Salz", "Für die Creme:", "200 g Sahne"),
                values.ingredients,
            )
        }

        @Test
        fun `a timer mark on its own line belongs to the step before`() {
            val values = RecipeImport.parse(
                "Brot\nSCHRITTE\n1. Den Teig gehen lassen.\n⏱ 1 Std., 30 Min.\n2. Backen.",
            ).values

            assertEquals(listOf("Den Teig gehen lassen. (1 Std., 30 Min.)", "Backen."), values.steps)
        }

        @Test
        fun `an unnumbered line continues its step and a first unnumbered line starts one`() {
            val values = RecipeImport.parse(
                "Suppe\nSCHRITTE\nVorweg alles bereitstellen.\n1. Aufkochen.\n2. Köcheln.\nDabei ständig rühren.",
            ).values

            assertEquals(
                listOf("Vorweg alles bereitstellen.", "Aufkochen.", "Köcheln. Dabei ständig rühren."),
                values.steps,
            )
        }

        @Test
        fun `an empty timer mark is dropped`() {
            assertEquals(listOf("Backen."), RecipeImport.parse("Brot\nSCHRITTE\n1. Backen. ⏱").values.steps)
        }
    }
}
