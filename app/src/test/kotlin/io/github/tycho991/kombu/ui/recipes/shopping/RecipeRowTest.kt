package io.github.tycho991.kombu.ui.recipes.shopping

import io.github.tycho991.kombu.ingredientparser.Rational
import io.github.tycho991.kombu.ingredientparser.ShoppingIngredient
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.shoppingcatalog.ItemMarks
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Collator
import java.util.Locale

/** Task 4.1 of recipe-shopping: the rows of the sheet (design D4). */
class RecipeRowTest {
    private val collator = Collator.getInstance(Locale.GERMAN).apply { strength = Collator.PRIMARY }
    private val marks = ItemMarks(CatalogLanguage.entries.map(ShoppingCatalog::load))

    private fun rows(vararg lines: String, factor: Rational = Rational.ONE, marks: ItemMarks? = this.marks) =
        recipeRows(lines.toList(), factor, marks, collator)

    private fun row(name: String, quantity: String? = null, staple: Boolean = false) =
        RecipeRow(ShoppingIngredient(name, quantity?.let { checkNotNull(ShoppingQuantity.parse(it)) }), staple)

    @Test
    fun `rows for a dough`() {
        val rows = rows(
            "Für den Teig:",
            "200 g Mehl",
            "250 ml lauwarmes Wasser",
            "1 Prise Salz",
            "50 g Mehl, zum Bestäuben",
        )
        assertEquals(listOf(row("Mehl", "250 g"), row("Salz", staple = true)), rows)
    }

    @Test
    fun `same name, quantities that do not add up`() {
        assertEquals(listOf(row("Butter")), rows("100 g Butter", "2 EL Butter"))
        assertEquals(listOf(row("Butter")), rows("2 EL Butter", "100 g Butter"))
        assertEquals(listOf(row("Butter")), rows("1 Pck. Butter", "100 g Butter"))
    }

    @Test
    fun `merging ignores case, keeps the first spelling and adds up across metric units`() {
        assertEquals(listOf(row("Zucker", "1.1 kg", staple = true)), rows("100 g Zucker", "1 kg zucker"))
        assertEquals(listOf(row("Eier", "3")), rows("2 Eier", "1 eier"))
    }

    @Test
    fun `water left out, staples marked, in either language`() {
        val rows = rows("2 l Wasser", "water", "Mineralwasser", "Olivenöl", "1 tsp salt", "2 Zwiebeln")
        assertEquals(
            listOf(
                row("Mineralwasser"),
                row("Olivenöl", staple = true),
                row("salt", staple = true),
                row("Zwiebeln", "2"),
            ),
            rows,
        )
    }

    @Test
    fun `scaled by the factor`() {
        assertEquals(listOf(row("Mehl", "300 g")), rows("200 g Mehl", factor = Rational.of(3, 2)))
    }

    @Test
    fun `without marks nothing is left out or marked`() {
        assertEquals(listOf(row("Wasser"), row("Salz")), rows("Wasser", "Salz", marks = null))
    }

    @Test
    fun `headings and empty names are dropped`() {
        assertEquals(emptyList<RecipeRow>(), rows("Für die Füllung:", "1 Prise(n)", ""))
    }
}
