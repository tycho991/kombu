package io.github.tycho991.kombu.ui.recipes.shopping

import io.github.tycho991.kombu.ingredientparser.IngredientParser
import io.github.tycho991.kombu.ingredientparser.Rational
import io.github.tycho991.kombu.ingredientparser.ShoppingIngredient
import io.github.tycho991.kombu.shoppingcatalog.ItemMark
import io.github.tycho991.kombu.shoppingcatalog.ItemMarks
import java.text.Collator

/** One row of the sheet that adds a recipe to the shopping list: an [ingredient] and whether it is a [staple]. */
data class RecipeRow(val ingredient: ShoppingIngredient, val staple: Boolean = false) {
    /** The row's name, unique among the rows of a sheet. */
    val name: String get() = ingredient.name
}

/**
 * The rows for the ingredient [lines] at [factor] (spec recipe-shopping, "Rows of the sheet", design D4): one per
 * name, ignoring case with [collator], the first spelling shown, without headings, empty names and items the [marks]
 * leave out of recipes, and with the pantry staples marked. A merged row adds up its quantities when all of them
 * have one and they add up, and has none otherwise. Without [marks], while the catalogs load, no row is marked.
 */
internal fun recipeRows(lines: List<String>, factor: Rational, marks: ItemMarks?, collator: Collator): List<RecipeRow> {
    val ingredients = lines
        .mapNotNull { ShoppingIngredient.of(IngredientParser.parse(it), factor) }
        .filter { marks?.markOf(it.name) != ItemMark.LEFT_OUT }
    return ingredients
        .groupBy { collator.getCollationKey(it.name) }
        .values
        .map { same ->
            val sum = same.map { it.quantity }.reduce { total, next -> next?.let { total?.plus(it) } }
            val name = same.first().name
            RecipeRow(ShoppingIngredient(name, sum), staple = marks?.markOf(name) == ItemMark.PANTRY)
        }
}
