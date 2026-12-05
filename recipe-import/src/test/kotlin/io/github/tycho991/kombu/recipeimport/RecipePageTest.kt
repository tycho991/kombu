package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.cookbookclient.RecipeTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Task 1.2 of recipe-from-link: spec recipe-import "Recipe from schema.org data", "Fields from a recipe page" and
 * "Image of an imported recipe" (design D1). The pages under `src/test/resources/pages` and below are synthetic; the
 * recipes and sites are invented (R4).
 */
class RecipePageTest {
    private val pageUrl = "https://example.org/rezepte/linsensuppe"

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/pages/$name")) { "missing fixture $name" }.readText()

    private fun read(name: String): ImportedRecipe = checkNotNull(RecipePage.read(fixture(name), pageUrl))

    /** A page with one JSON-LD block holding [recipe], the members of a `Recipe` object. */
    private fun page(recipe: String): ImportedRecipe = checkNotNull(
        RecipePage.read(
            """<html><head><script type="application/ld+json">{"@type": "Recipe", $recipe}</script></head></html>""",
            pageUrl,
        ),
    )

    @Nested
    inner class RecipeFromSchemaOrgData {
        @Test
        fun `a recipe page gives name ingredients steps and no notes`() {
            val imported = read("recipe-page.html")
            val values = imported.values

            assertEquals("Linsensuppe", values.name)
            assertEquals("Eine würzige Suppe & schnell gemacht.", values.description)
            assertEquals(
                listOf("200 g rote Linsen", "1 Zwiebel", "2 Karotten", "1 l Gemüsebrühe", "1 TL Kreuzkümmel"),
                values.ingredients,
            )
            assertEquals(
                listOf(
                    "Zwiebel und Karotten würfeln.",
                    "Mit den Linsen in der Brühe 20 Minuten kochen.",
                    "Mit Kreuzkümmel abschmecken.",
                ),
                values.steps,
            )
            assertEquals("Suppe", values.category)
            assertEquals(emptySet<ImportNote>(), imported.notes)
        }

        @Test
        fun `a recipe inside a graph is read from the Recipe`() {
            val values = read("graph.html").values

            assertEquals("Erbsensuppe", values.name)
            assertEquals(listOf("300 g Erbsen", "1 Zwiebel"), values.ingredients)
        }

        @Test
        fun `a type list containing Recipe counts and the first of two recipes is read`() {
            val imported = read("two-recipes.html")

            assertEquals("Kartoffelsalat", imported.values.name)
            assertEquals(4, imported.values.servings)
        }

        @Test
        fun `a recipe as the main entity of a page is read`() {
            val html = """<script type="application/ld+json">
                {"@type": "WebPage", "mainEntity": {"@type": "https://schema.org/Recipe", "name": "Rührei"}}
                </script>"""

            assertEquals("Rührei", RecipePage.read(html, pageUrl)?.values?.name)
        }

        @Test
        fun `a page without a recipe gives null`() {
            assertNull(RecipePage.read(fixture("no-recipe.html"), pageUrl))
            assertNull(RecipePage.read("", pageUrl))
            assertNull(RecipePage.read("""<script type="application/ld+json">"Recipe"</script>""", pageUrl))
        }

        @Test
        fun `a page whose only block is broken gives null`() {
            val html = """<script type="application/ld+json">{"@type": "Recipe", "name": </script>"""

            assertNull(RecipePage.read(html, pageUrl))
        }

        @Test
        fun `a block nested too deeply is skipped and the next one is read`() {
            fun nested(inner: String) = "[".repeat(DEEP) + inner + "]".repeat(DEEP)
            val deepRecipe = nested("""{"@type": "Recipe", "name": "Tief"}""")
            val deepSteps = """{"@type": "Recipe", "name": "Tief", "recipeInstructions": ${nested("\"x\"")}}"""
            val recipe = """{"@type": "Recipe", "name": "Linsensuppe"}"""
            val html = listOf(deepRecipe, deepSteps, recipe)
                .joinToString("") { """<script type="application/ld+json">$it</script>""" }

            assertEquals("Linsensuppe", RecipePage.read(html, pageUrl)?.values?.name)
        }
    }

    @Nested
    inner class Steps {
        @Test
        fun `steps in sections start with the section name`() {
            val values = read("sections.html").values

            assertEquals(
                listOf(
                    "Teig: Den Teig ausrollen.",
                    "In Quadrate schneiden.",
                    "Füllung: Äpfel würfeln und mit Zucker mischen.",
                ),
                values.steps,
            )
        }

        @Test
        fun `a HowToStep without text gives its name`() {
            val values = page(""""recipeInstructions": [{"@type": "HowToStep", "name": "Ruhen lassen."}]""").values

            assertEquals(listOf("Ruhen lassen."), values.steps)
        }

        @Test
        fun `instructions as plain text are split at line breaks`() {
            val steps = read("graph.html").values.steps

            assertEquals(listOf("Zwiebel würfeln.", "Mit den Erbsen kochen.", "Pürieren."), steps)
        }

        @Test
        fun `instructions as HTML text are split at paragraphs and line breaks`() {
            val values = page(
                """"recipeInstructions": "<p>Mehl sieben.</p><p>Eier unterr&uuml;hren.<br/>Backen.</p>"""",
            )

            assertEquals(listOf("Mehl sieben.", "Eier unterrühren.", "Backen."), values.values.steps)
        }

        @Test
        fun `a single section object and a nameless section are read`() {
            val values = page(
                """"recipeInstructions": {"@type": "HowToSection", "itemListElement": ["Rühren.", "Backen."]}""",
            ).values

            assertEquals(listOf("Rühren.", "Backen."), values.steps)
        }

        @Test
        fun `an empty named section keeps its name`() {
            val values = page(
                """"recipeInstructions": [{"@type": "HowToSection", "name": "Deko", "itemListElement": []}]""",
            ).values

            assertEquals(listOf("Deko"), values.steps)
        }
    }

    @Nested
    inner class Fields {
        @ParameterizedTest
        @ValueSource(
            strings = ["\"4 Portionen\"", "4", "4.0", "[\"4\", \"4 Portionen\"]", "[\"\", \"für 4 Personen\"]"],
        )
        fun `the yield gives the first number`(yield: String) {
            assertEquals(4, page(""""recipeYield": $yield""").values.servings)
        }

        @Test
        fun `a yield without a number gives no servings`() {
            val imported = page(""""recipeYield": "eine Form", "recipeIngredient": ["1 Ei"]""")

            assertNull(imported.values.servings)
            assertEquals(setOf(ImportNote.SERVINGS_MISSING), imported.notes)
        }

        @Test
        fun `ISO times are read in whole minutes`() {
            val values = read("recipe-page.html").values

            assertEquals(RecipeTime.Known(15.minutes), values.prepTime)
            assertEquals(RecipeTime.Known(1.hours), values.cookTime)
            assertEquals(RecipeTime.Known(75.minutes), values.totalTime)
        }

        @Test
        fun `zero, unreadable and seconds-only times are handled`() {
            val values = page(""""prepTime": "PT0M", "cookTime": "20 Minuten", "totalTime": "PT40S"""").values

            assertNull(values.prepTime)
            assertNull(values.cookTime)
            assertEquals(RecipeTime.Known(1.minutes), values.totalTime)
        }

        @Test
        fun `keywords as text and as a list`() {
            assertEquals(listOf("vegetarisch", "schnell"), read("recipe-page.html").values.keywords)
            assertEquals(listOf("vegetarisch", "schnell"), read("graph.html").values.keywords)
        }

        @Test
        fun `the first category of a list is taken`() {
            assertEquals("Suppe", read("graph.html").values.category)
        }

        @Test
        fun `markup in a text is removed and entities are decoded`() {
            val values = page(
                """
                "name": "Kuchen&nbsp;&#8211; einfach",
                "recipeInstructions": ["Mehl &amp; Zucker <b>gut</b> verrühren."],
                "recipeIngredient": [
                    "&frac12; TL Salz", "200&#x20;g Mehl", "1 &unknown; Prise", "3 &lt;b&gt;Eier&lt;/b&gt;"
                ]
                """,
            ).values

            assertEquals("Kuchen – einfach", values.name)
            assertEquals(listOf("Mehl & Zucker gut verrühren."), values.steps)
            assertEquals(listOf("½ TL Salz", "200 g Mehl", "1 &unknown; Prise", "3 Eier"), values.ingredients)
        }

        @Test
        fun `older pages name their ingredients ingredients`() {
            assertEquals(listOf("2 Eier"), page(""""ingredients": ["2 Eier"]""").values.ingredients)
            val asText = page(""""ingredients": "2 Eier\n1 Prise Salz"""").values

            assertEquals(listOf("2 Eier", "1 Prise Salz"), asText.ingredients)
        }

        @Test
        fun `the source link is the page address`() {
            assertEquals(pageUrl, read("recipe-page.html").values.sourceUrl)
        }

        @Test
        fun `a recipe with neither ingredients nor steps notes that little was found`() {
            val imported = page(""""name": "Leer", "recipeYield": 2""")

            assertEquals(setOf(ImportNote.LITTLE_FOUND), imported.notes)
        }
    }

    @Nested
    inner class Image {
        @Test
        fun `an ImageObject gives its url`() {
            assertEquals("https://example.org/bilder/linsensuppe.jpg", read("recipe-page.html").imageUrl)
        }

        @Test
        fun `a list gives its first address, resolved against the page`() {
            assertEquals("https://example.org/bilder/erbsensuppe-16x9.jpg", read("graph.html").imageUrl)
        }

        @Test
        fun `a text gives its address`() {
            assertEquals("http://example.org/a.jpg", page(""""image": " http://example.org/a.jpg """").imageUrl)
        }

        @Test
        fun `an ImageObject with only a contentUrl gives it`() {
            assertEquals(
                "https://example.org/b.jpg",
                page(""""image": [{"@type": "ImageObject", "contentUrl": "https://example.org/b.jpg"}]""").imageUrl,
            )
        }

        @Test
        fun `addresses that are not web addresses are skipped`() {
            assertEquals(
                "https://example.org/c.jpg",
                page(
                    """
                    "image": ["data:image/png;base64,AAAA", "ftp://example.org/x.jpg", "https://example.org/c.jpg"]
                    """,
                ).imageUrl,
            )
            assertNull(page(""""image": "ht tp://kaputt"""").imageUrl)
        }

        @Test
        fun `an image on a host with umlauts is kept`() {
            val image = page(""""image": "https://bücher.example/l.jpg"""").imageUrl
            assertEquals("https://xn--bcher-kva.example/l.jpg", image)
        }

        @Test
        fun `a recipe without an image has none`() {
            assertNull(read("sections.html").imageUrl)
        }
    }

    private companion object {
        /** Deeper than the reader accepts, yet parsed by kotlinx.serialization, which refuses far deeper input. */
        const val DEEP = 100
    }
}
