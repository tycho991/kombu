package io.github.tycho991.kombu.ingredientparser

import java.math.BigDecimal

/**
 * A unit of a shopping quantity (spec shopping-list, "Quantities of items"). A count has no unit.
 *
 * The parser never returns display text; the app maps these identifiers to its own string resources.
 */
public enum class ShoppingUnit(
    /** The language-neutral code in the stored form, for example `g` or `package`. */
    public val code: String,
) {
    /** Gram (`g`). */
    GRAM("g"),

    /** Kilogram (`kg`). */
    KILOGRAM("kg"),

    /** Millilitre (`ml`). */
    MILLILITER("ml"),

    /** Litre (`l`). */
    LITER("l"),

    /** Package (`package`), also read from a small packet such as `Pck.`. */
    PACKAGE("package"),

    /** Can or tin (`can`). */
    CAN("can"),

    /** Bunch (`bunch`). */
    BUNCH("bunch"),
}

/**
 * How much of a shopping item to buy: a count when [unit] is `null`, or an amount in [unit].
 *
 * The stored form is language-neutral, so that household members with different app languages read the same
 * quantity: a number with `.` as decimal separator, followed by a space and [ShoppingUnit.code] unless it is a
 * count, for example `2`, `500 g` or `1.5 l` (design D1 of shopping-quantities).
 */
public data class ShoppingQuantity(
    /** The number; always positive, whole for a count, and with at most three decimals. */
    public val value: Rational,
    /** The unit, or `null` for a count. */
    public val unit: ShoppingUnit? = null,
) {
    init {
        require(value.isPositive) { "A quantity must be positive" }
        require(unit != null || value.isWhole) { "A count must be whole" }
        require(fitsDecimals(value)) { "A quantity has at most three decimals" }
    }

    /** Returns the stored form, for example `500 g`. */
    public fun toStored(): String {
        val number = BigDecimal.valueOf(value.numerator)
            .divide(BigDecimal.valueOf(value.denominator))
            .stripTrailingZeros()
            .toPlainString()
        return if (unit == null) number else "$number ${unit.code}"
    }

    /**
     * Returns the sum of this quantity and [other], or `null` when they cannot be added up. Two counts, or two
     * amounts in the same unit, add up as they are. Grams and kilograms, or millilitres and litres, add up
     * as one kind: the sum is in the large unit when one of them is in it or the sum reaches 1000 of the small
     * unit, and in the small unit otherwise. Every other pair gives `null`.
     */
    public operator fun plus(other: ShoppingQuantity): ShoppingQuantity? {
        val pair = METRIC_PAIRS.firstOrNull { (small, large) -> unit in setOf(small, large) }
        val sameKind = pair != null && other.unit in pair.toList()
        return when {
            sameKind -> metricSum(other, checkNotNull(pair).first, pair.second)
            unit == other.unit -> (value + other.value).takeIf(::fitsDecimals)?.let { ShoppingQuantity(it, unit) }
            else -> null
        }
    }

    /**
     * Returns this quantity in [target] (design D2 of smarter-quantities): the same quantity when [target] is its
     * unit, the converted number between grams and kilograms or between millilitres and litres, and `null` for every
     * other pair and for a converted number with more than three decimals.
     */
    public fun convertedTo(target: ShoppingUnit?): ShoppingQuantity? {
        val pair = metricPair(target)
        val converted = when {
            target == unit -> value
            pair == null -> null
            target == pair.second -> value / THOUSAND
            else -> value * THOUSAND
        }
        return converted?.takeIf(::fitsDecimals)?.let { ShoppingQuantity(it, target) }
    }

    /**
     * Whether [convertedTo] converts this quantity to [target] by its kind: the same unit, grams and kilograms, or
     * millilitres and litres. A converted number may still have too many decimals, so that [convertedTo] gives `null`.
     */
    public fun convertsTo(target: ShoppingUnit?): Boolean = target == unit || metricPair(target) != null

    private fun metricPair(target: ShoppingUnit?): Pair<ShoppingUnit, ShoppingUnit>? =
        METRIC_PAIRS.firstOrNull { (small, large) -> setOf(unit, target) == setOf(small, large) }

    private fun metricSum(other: ShoppingQuantity, small: ShoppingUnit, large: ShoppingUnit): ShoppingQuantity? {
        val total = inSmall(this, large) + inSmall(other, large)
        val inLarge = total / THOUSAND
        val inLargeUnit = total >= THOUSAND || unit == large || other.unit == large
        return when {
            inLargeUnit && fitsDecimals(inLarge) -> ShoppingQuantity(inLarge, large)
            fitsDecimals(total) -> ShoppingQuantity(total, small)
            else -> null
        }
    }

    /** Reading, typing and the wheel steps of shopping quantities. */
    public companion object {
        /** One piece, the quantity an item or an input without quantity counts as when adding up. */
        public val ONE: ShoppingQuantity = ShoppingQuantity(Rational.ONE)

        private const val MAX_TYPED_COUNT = 99L
        private const val DECIMAL_SCALE = 1_000L
        private val THOUSAND = Rational.of(1_000)
        private val METRIC_PAIRS = listOf(
            ShoppingUnit.GRAM to ShoppingUnit.KILOGRAM,
            ShoppingUnit.MILLILITER to ShoppingUnit.LITER,
        )
        private val STORED = Regex("(\\d{1,9}(?:\\.\\d{1,3})?)(?: ([a-z]+))?")
        private val ARTICLE = Regex("^(?:of|a|an)\\s+", RegexOption.IGNORE_CASE)
        private const val ENTRY_NAME = "Item"

        /** The wheel steps per unit (design D1 of item-details-redesign): fine, then coarse, on common sizes. */
        private val STEPS: Map<ShoppingUnit?, String> = mapOf(
            null to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50 60 75 100",
            ShoppingUnit.GRAM to
                "10 20 25 50 75 100 125 150 200 250 300 400 500 750 1000 1500 2000 2500 3000 4000 5000",
            ShoppingUnit.KILOGRAM to "0.25 0.5 0.75 1 1.5 2 2.5 3 4 5 7.5 10 15 20 25 30 40 50",
            ShoppingUnit.MILLILITER to
                "10 20 50 100 125 150 200 250 300 330 400 500 750 1000 1500 2000 2500 3000 4000 5000",
            ShoppingUnit.LITER to "0.2 0.25 0.33 0.5 0.7 0.75 1 1.5 2 3 4 5 6 10 12 15 20 25 30 40 50",
            ShoppingUnit.PACKAGE to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50",
            ShoppingUnit.CAN to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50",
            ShoppingUnit.BUNCH to "1 2 3 4 5 6 7 8 9 10 12 15 20 25 30 40 50",
        )

        /**
         * Reads the stored form written by [toStored]. Returns `null` for anything else, such as a value from a
         * newer version with a unit this version does not know; the caller keeps such a value as it is.
         */
        public fun parse(stored: String): ShoppingQuantity? {
            val match = STORED.matchEntire(stored) ?: return null
            val value = Rational.parse(match.groupValues[1])
            val code = match.groupValues[2]
            val unit = ShoppingUnit.entries.firstOrNull { it.code == code }
            val known = code.isEmpty() || unit != null
            val valid = value != null && value.isPositive && known && (unit != null || value.isWhole)
            return if (valid) ShoppingQuantity(checkNotNull(value), unit) else null
        }

        /**
         * Reads a quantity typed in front of a name, such as `500g Mehl`, `2 Äpfel` or `1 Pck. Hefe`, in German or
         * English. Returns the quantity and the name, the text after the quantity and its unit, trimmed. A count
         * must be whole and from 1 to 99; an amount must be in a [ShoppingUnit] and have at most three decimals.
         * Ranges, approximate quantities, quantities without name and anything else give no quantity and the
         * whole trimmed text as name.
         */
        public fun fromInput(text: String): Pair<ShoppingQuantity?, String> {
            val trimmed = text.trim()
            return typed(trimmed) ?: (null to trimmed)
        }

        /** Reads [text] as in [fromInput]; a number without unit text is an amount in [default] unless it is `null`. */
        private fun typed(text: String, default: ShoppingUnit? = null): Pair<ShoppingQuantity, String>? {
            val line = (IngredientParser.parse(text) as? IngredientLine.Measured)
                ?.takeIf { !it.approximate && !it.amount.isRange }
            val typedUnit = line?.unit
            val bare = typedUnit == null
            val counted = if (bare) default == null else typedUnit == IngredientUnit.PIECE
            val unit = if (bare) default else SHOPPING_UNITS[typedUnit]
            val name = line?.let { nameAfter(text, it) }
            val value = line?.amount?.min
            val fits = when {
                // Nothing to buy is no quantity: "0" and "0 g" stay text instead of failing the check below.
                value == null || !value.isPositive || name.isNullOrEmpty() -> false

                counted -> value.isWhole && value <= Rational.of(MAX_TYPED_COUNT)

                else -> unit != null && fitsDecimals(value)
            }
            return if (fits) ShoppingQuantity(checkNotNull(value), unit) to checkNotNull(name) else null
        }

        /** The text after the quantity and its unit, or `null` when they are not followed by a space. */
        private fun nameAfter(text: String, line: IngredientLine.Measured): String? {
            val afterQuantity = text.substring(line.quantityRange.last + 1)
            val unitText = line.unitText
            val rest = when {
                unitText == null -> afterQuantity
                afterQuantity.trimStart().startsWith(unitText) -> afterQuantity.trimStart().substring(unitText.length)
                else -> null
            }
            val separated = rest != null && (rest.isEmpty() || rest.first().isWhitespace())
            return if (separated) checkNotNull(rest).trim().replaceFirst(ARTICLE, "") else null
        }

        /**
         * Reads a quantity typed on its own, such as `0,7 l`, `3 Dosen` or `2`, in German or English (design D2 of
         * item-details-redesign). It follows the rules of [fromInput]: a count must be whole and from 1 to 99, an
         * amount must be in a [ShoppingUnit] and have at most three decimals. Returns `null` for anything else,
         * including text after the quantity and its unit.
         */
        public fun fromEntry(text: String): ShoppingQuantity? = fromEntry(text, null)

        /**
         * Reads a quantity typed on its own like [fromEntry] (design D1 of smarter-quantities), except that a number
         * typed without unit, such as `750` or `1,5`, is an amount in [unit] with at most three decimals. With
         * [unit] `null` it is a count, as in [fromEntry]. A typed unit, `Stück` included, always wins.
         */
        public fun fromEntry(text: String, unit: ShoppingUnit?): ShoppingQuantity? =
            // A placeholder name lets the parsing of fromInput check the quantity; nothing may come before it.
            text.trim().takeIf { it.isNotEmpty() }
                ?.let { typed("$it $ENTRY_NAME", unit) }
                ?.takeIf { (_, name) -> name == ENTRY_NAME }
                ?.first

        /**
         * The steps of the quantity wheel for [unit], or for a count when `null`, from small to large: fine at first,
         * coarser later, up to household sizes (design D1 of item-details-redesign).
         */
        public fun steps(unit: ShoppingUnit?): List<ShoppingQuantity> =
            STEPS.getValue(unit).split(' ').map { ShoppingQuantity(checkNotNull(Rational.parse(it)), unit) }

        private fun inSmall(quantity: ShoppingQuantity, large: ShoppingUnit): Rational =
            if (quantity.unit == large) quantity.value * THOUSAND else quantity.value

        /** Whether [value] has at most three decimals, so that the stored form is exact. */
        private fun fitsDecimals(value: Rational): Boolean = DECIMAL_SCALE % value.denominator == 0L
    }
}

/**
 * The parser units that are also shopping units, with the shopping unit each one becomes; shared by typed input and
 * the shopping form of ingredient lines (design D1 of recipe-shopping).
 */
internal val SHOPPING_UNITS: Map<IngredientUnit, ShoppingUnit> = mapOf(
    IngredientUnit.GRAM to ShoppingUnit.GRAM,
    IngredientUnit.KILOGRAM to ShoppingUnit.KILOGRAM,
    IngredientUnit.MILLILITER to ShoppingUnit.MILLILITER,
    IngredientUnit.LITER to ShoppingUnit.LITER,
    IngredientUnit.PACKAGE to ShoppingUnit.PACKAGE,
    IngredientUnit.PACKET to ShoppingUnit.PACKAGE,
    IngredientUnit.CAN to ShoppingUnit.CAN,
    IngredientUnit.BUNCH to ShoppingUnit.BUNCH,
)
