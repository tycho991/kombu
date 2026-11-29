package io.github.tycho991.kombu.ui.recipes

import io.github.tycho991.kombu.ingredientparser.IngredientLine
import io.github.tycho991.kombu.ingredientparser.IngredientParser
import io.github.tycho991.kombu.ingredientparser.Rational
import io.github.tycho991.kombu.ingredientparser.ScaledText
import io.github.tycho991.kombu.ingredientparser.StepQuantities
import io.github.tycho991.kombu.ui.recipes.detail.IngredientRow
import java.util.Locale

/**
 * The factor from the [stored] servings to the [shown] ones; one when the recipe states no servings. The recipe
 * view and cooking mode scale by it (spec recipe-browsing "Scaled servings", cooking-mode).
 */
fun scalingFactor(stored: Int?, shown: Int?): Rational =
    if (stored == null || shown == null) Rational.ONE else Rational.of(shown.toLong(), stored.toLong())

/**
 * The ingredient [lines] as shown at [factor]: measured lines in the kitchen form of their unit, also at factor one,
 * so that `1/2 Limette` reads `½ Limette` either way; lines without a quantity as written and marked while scaling.
 */
fun scaledIngredients(lines: List<String>, factor: Rational, locale: Locale): List<IngredientRow> {
    val scaling = factor != Rational.ONE
    return lines.map { line ->
        when (val parsed = IngredientParser.parse(line)) {
            is IngredientLine.Heading -> IngredientRow(parsed.text, heading = true)
            is IngredientLine.Measured -> IngredientRow(parsed.displayText(locale, factor))
            is IngredientLine.Unmeasured -> IngredientRow(parsed.original, unscaled = scaling)
        }
    }
}

/** The [steps] with their measured quantities scaled by [factor] (design D2, D3 of cooking-mode). */
fun scaledSteps(steps: List<String>, factor: Rational, locale: Locale): List<ScaledText> =
    steps.map { StepQuantities.display(it, locale, factor) }
