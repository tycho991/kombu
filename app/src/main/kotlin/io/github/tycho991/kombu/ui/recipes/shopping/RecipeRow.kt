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

/** The ingredient [lines] of one recipe at [factor], for the planned meal [meal] when it comes from the plan. */
data class ShoppingPart(val lines: List<String>, val factor: Rational, val meal: String? = null)

/**
 * The rows for the ingredient [lines] at [factor] (spec recipe-shopping, "Rows of the sheet", design D4): one per
 * name, ignoring case with [collator], the first spelling shown, without headings, empty names and items the [marks]
 * leave out of recipes, and with the pantry staples marked. A merged row adds up its quantities when all of them
 * have one and they add up, and has none otherwise. Without [marks], while the catalogs load, no row is marked.
 */
internal fun recipeRows(lines: List<String>, factor: Rational, marks: ItemMarks?, collator: Collator): List<RecipeRow> =
    recipeRows(listOf(ShoppingPart(lines, factor)), marks, collator)

/**
 * The rows for several [parts], such as the planned meals of some days (design D9 of meal-plan): each part's lines
 * are scaled by its own factor, then the rows are formed over all of them as for one recipe.
 */
internal fun recipeRows(parts: List<ShoppingPart>, marks: ItemMarks?, collator: Collator): List<RecipeRow> {
    val ingredients = parts
        .flatMap { part -> part.lines.mapNotNull { ShoppingIngredient.of(IngredientParser.parse(it), part.factor) } }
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
