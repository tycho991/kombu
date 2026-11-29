package io.github.tycho991.kombu.ingredientparser

import java.util.Locale

/**
 * A quantity with a measuring unit found in a recipe step, such as `200 g` in `200 g Mehl unterrühren`.
 *
 * @property start the index of the first character of the quantity in the step text, after an approximation
 *   word such as `ca.`.
 * @property end the index after the quantity's last character; the unit follows from here, glued or after spaces.
 * @property amount the quantity, a single value or a range.
 * @property unit the measuring unit; [IngredientUnit.isMeasure] is always `true`.
 * @property unitText the unit as written, for example `EL`.
 */
public data class StepQuantity(
    val start: Int,
    val end: Int,
    val amount: Amount,
    val unit: IngredientUnit,
    val unitText: String,
)

/**
 * A step text with scaled quantities.
 *
 * @property text the text to show.
 * @property highlights the positions of each replaced quantity together with its unit in [text], in order, for
 *   example to show them in bold.
 */
public data class ScaledText(val text: String, val highlights: List<IntRange>)

/**
 * Finds and scales the quantities with a measuring unit in the free text of recipe steps, such as
 * `200 g Mehl und 1/2 TL Salz unterrühren`, in German and English.
 *
 * Quantities are read with the notations of ingredient lines: integers, decimals, ASCII and Unicode fractions,
 * mixed numbers and ranges. A quantity counts only when a unit with [IngredientUnit.isMeasure] follows it, glued
 * or after spaces. Counted items (`3 Eier`), pieces (`4 Scheiben`), temperatures (`180 °C`), lengths (`2 cm`) and
 * times (`20 Minuten`) stay as written, and a number must not follow a letter or a digit. The object is stateless
 * and thread-safe, and neither function throws.
 */
public object StepQuantities {
    private val BOUNDARY = Regex("""[\p{L}\d.,/]""")
    private val QUANTITY_START = Regex("""[\d${Rational.unicodeFractionCharacters}]""")

    /** The quantities with a measuring unit in [text], in the order they appear. */
    public fun find(text: String): List<StepQuantity> {
        val found = mutableListOf<StepQuantity>()
        var position = 0
        while (position < text.length) {
            val quantity = quantityAt(text, position)
            if (quantity == null) {
                position++
            } else {
                found += quantity
                position = quantity.end
            }
        }
        return found
    }

    /**
     * The [text] with every found quantity multiplied by [factor] and written in the form of its unit for [locale]
     * (see [QuantityStyle]); the rest of the text is unchanged. At factor one the quantities are written in that
     * form too, so `1/2 TL` reads `½ TL`, as in ingredient lines. Throws [IllegalArgumentException] if [factor] is
     * zero or negative.
     */
    public fun display(text: String, locale: Locale, factor: Rational = Rational.ONE): ScaledText {
        require(factor.isPositive) { "Scaling factor must be positive" }
        val result = StringBuilder()
        val highlights = mutableListOf<IntRange>()
        var copied = 0
        for (quantity in find(text)) {
            result.append(text, copied, quantity.start)
            val start = result.length
            result.append(quantity.amount.scaledBy(factor).format(locale, QuantityStyle.of(quantity.unit)))
            val unitEnd = text.indexOf(quantity.unitText, quantity.end) + quantity.unitText.length
            result.append(text, quantity.end, unitEnd)
            highlights += start until result.length
            copied = unitEnd
        }
        result.append(text, copied, text.length)
        return ScaledText(result.toString(), highlights)
    }

    private fun quantityAt(text: String, position: Int): StepQuantity? {
        val startsQuantity = QUANTITY_START.matchesAt(text, position) || text.startsWithApproximation(position)
        val afterBoundary = position == 0 || !BOUNDARY.matchesAt(text, position - 1)
        val match = if (startsQuantity && afterBoundary) QuantityReader.read(text, position) else null
        val rest = match?.let { text.substring(it.end) }
        val unit = rest?.let { IngredientParser.findUnit(it.trimStart()) }?.takeIf { it.first.isMeasure }
        return if (match != null && unit != null) {
            StepQuantity(match.range.first, match.end, match.amount, unit.first, unit.second)
        } else {
            null
        }
    }

    private fun String.startsWithApproximation(position: Int): Boolean =
        APPROXIMATIONS.any { regionMatches(position, it, 0, it.length, ignoreCase = true) }

    private val APPROXIMATIONS = listOf("ca", "circa", "etwa", "about", "approx", "~")
}
