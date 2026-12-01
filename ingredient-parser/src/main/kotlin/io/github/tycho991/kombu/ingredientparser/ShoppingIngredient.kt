package io.github.tycho991.kombu.ingredientparser

/**
 * An ingredient line in the form it goes on a shopping list (spec ingredient-parsing, "Shopping form of an
 * ingredient line", design D1 of recipe-shopping): the [name] without notes and the [quantity] to buy, or `null`
 * when the line's unit is not one you buy in, such as a tablespoon or a pinch.
 */
public data class ShoppingIngredient(
    /** The ingredient's name without notes, never empty. */
    public val name: String,
    /** The quantity to buy, or `null` to add the name only. */
    public val quantity: ShoppingQuantity? = null,
) {
    /** Making the shopping form of a parsed line. */
    public companion object {
        private const val WHOLE = 1L
        private const val THREE_DECIMALS = 1_000L
        private val MILLILITERS_PER_CENTILITER = Rational.of(10)

        private val ROUNDING = mapOf(
            ShoppingUnit.GRAM to WHOLE,
            ShoppingUnit.MILLILITER to WHOLE,
            ShoppingUnit.KILOGRAM to THREE_DECIMALS,
            ShoppingUnit.LITER to THREE_DECIMALS,
            ShoppingUnit.PACKAGE to WHOLE,
            ShoppingUnit.CAN to WHOLE,
            ShoppingUnit.BUNCH to WHOLE,
        )

        /**
         * Returns the shopping form of [line] scaled by [factor], which must be positive, or `null` for a heading
         * and for a line with an empty name. A line without quantity gives its text before any notes. A measured
         * line keeps grams, kilograms, millilitres, litres, packages, cans, bunches and counts, takes centilitres
         * as millilitres and the upper bound of a range, and rounds up: counts, packages, cans, bunches, grams and
         * millilitres to whole numbers, kilograms and litres to three decimals. Every other unit gives no
         * quantity. An approximate quantity counts as stated.
         */
        public fun of(line: IngredientLine, factor: Rational = Rational.ONE): ShoppingIngredient? {
            require(factor.isPositive) { "Scaling factor must be positive" }
            return when (line) {
                is IngredientLine.Heading -> null
                is IngredientLine.Unmeasured -> named(NoteSplitter.split(line.original).name, null)
                is IngredientLine.Measured -> named(line.name, quantity(line, factor))
            }
        }

        private fun named(name: String, quantity: ShoppingQuantity?): ShoppingIngredient? =
            name.trim().takeIf { it.isNotEmpty() }?.let { ShoppingIngredient(it, quantity) }

        private fun quantity(line: IngredientLine.Measured, factor: Rational): ShoppingQuantity? {
            val value = (line.amount.max * factor).takeIf { it.isPositive } ?: return null
            return when (val unit = line.unit) {
                null, IngredientUnit.PIECE -> ShoppingQuantity(value.ceilTo(WHOLE))
                IngredientUnit.CENTILITER -> rounded(value * MILLILITERS_PER_CENTILITER, ShoppingUnit.MILLILITER)
                else -> SHOPPING_UNITS[unit]?.let { rounded(value, it) }
            }
        }

        private fun rounded(value: Rational, unit: ShoppingUnit): ShoppingQuantity =
            ShoppingQuantity(value.ceilTo(ROUNDING.getValue(unit)), unit)
    }
}
