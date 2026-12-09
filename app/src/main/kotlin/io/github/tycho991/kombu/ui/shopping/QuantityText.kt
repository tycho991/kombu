package io.github.tycho991.kombu.ui.shopping

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * The stored quantity [stored] in the app language, such as `1,5 l` or `2 Packungen` (design D5 of
 * shopping-quantities). A value Kombu cannot read is shown as it is stored.
 */
@Composable
internal fun quantityText(stored: String): String = ShoppingQuantity.parse(stored)?.let { quantityText(it) } ?: stored

/** [quantity] in the app language: the number in the locale's format, followed by the unit's name. */
@Composable
internal fun quantityText(quantity: ShoppingQuantity): String {
    val number = formatNumber(quantity, LocalConfiguration.current.locales[0])
    return when (val unit = quantity.unit) {
        null -> number

        else -> UNIT_TEXTS.getValue(unit).let { text ->
            if (text.plural != null) {
                pluralStringResource(text.plural, pluralCount(quantity), number)
            } else {
                stringResource(checkNotNull(text.single), number)
            }
        }
    }
}

/** The number of [quantity] alone in the app language, such as `0,33`, for the quantity wheel. */
@Composable
internal fun numberText(quantity: ShoppingQuantity): String = formatNumber(
    quantity,
    LocalConfiguration.current.locales[0],
)

/** The name of [unit] alone, for its chip; "piece" for a count. */
@Composable
internal fun unitName(unit: ShoppingUnit?): String = stringResource(
    when (unit) {
        null -> R.string.shopping_unit_piece_name
        ShoppingUnit.GRAM -> R.string.shopping_unit_g_name
        ShoppingUnit.KILOGRAM -> R.string.shopping_unit_kg_name
        ShoppingUnit.MILLILITER -> R.string.shopping_unit_ml_name
        ShoppingUnit.LITER -> R.string.shopping_unit_l_name
        ShoppingUnit.PACKAGE -> R.string.shopping_unit_package_name
        ShoppingUnit.CAN -> R.string.shopping_unit_can_name
        ShoppingUnit.BUNCH -> R.string.shopping_unit_bunch_name
    },
)

/** A unit's text: a format with the number, either one for every number or a plural. */
private class UnitText(@param:StringRes val single: Int? = null, @param:PluralsRes val plural: Int? = null)

private val UNIT_TEXTS = mapOf(
    ShoppingUnit.GRAM to UnitText(single = R.string.shopping_unit_g),
    ShoppingUnit.KILOGRAM to UnitText(single = R.string.shopping_unit_kg),
    ShoppingUnit.MILLILITER to UnitText(single = R.string.shopping_unit_ml),
    ShoppingUnit.LITER to UnitText(single = R.string.shopping_unit_l),
    ShoppingUnit.PACKAGE to UnitText(plural = R.plurals.shopping_unit_package),
    ShoppingUnit.CAN to UnitText(plural = R.plurals.shopping_unit_can),
    ShoppingUnit.BUNCH to UnitText(plural = R.plurals.shopping_unit_bunch),
)

/** The count that selects the plural form: the number when it is whole, else one that gives "other". */
private fun pluralCount(quantity: ShoppingQuantity): Int =
    if (quantity.value.isWhole) quantity.value.numerator.toInt() else NOT_WHOLE

/** In English and German, a number that is not whole, such as 1.5, takes the "other" form, as 2 does. */
private const val NOT_WHOLE = 2

/** The number with up to three decimals and the locale's decimal separator, without grouping. */
private fun formatNumber(quantity: ShoppingQuantity, locale: Locale): String {
    val value = BigDecimal.valueOf(quantity.value.numerator).divide(BigDecimal.valueOf(quantity.value.denominator))
    return DecimalFormat("0.###", DecimalFormatSymbols.getInstance(locale)).format(value)
}
