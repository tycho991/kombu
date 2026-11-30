package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit

/** The units offered as chips, in this order; `null` is a count ("piece"). */
private val UNITS: List<ShoppingUnit?> = listOf(null) + ShoppingUnit.entries

/**
 * The quantity of an item as chips only (design D4 of shopping-quantities): one chip per unit, the typical values of
 * the chosen unit, and "None". [stored] is the quantity in its stored form; [onChange] gets the new stored form, or
 * `null` to clear it. A quantity without a chip of its own is shown first and selected, so it stays unless the user
 * chooses another; a stored value Kombu cannot read selects no chip and stays as well.
 */
@Composable
internal fun QuantityChips(stored: String?, editable: Boolean, onChange: (String?) -> Unit) {
    val current = stored?.let(ShoppingQuantity::parse)
    var unitCode by rememberSaveable { mutableStateOf(current?.unit?.code.orEmpty()) }
    val unit = ShoppingUnit.entries.firstOrNull { it.code == unitCode }
    val chips = ShoppingQuantity.chips(unit)
    val extra = current?.takeIf { it.unit == unit && it !in chips }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.shopping_item_quantity), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UNITS.forEach { option ->
                FilterChip(
                    selected = option == unit,
                    onClick = { unitCode = option?.code.orEmpty() },
                    label = { Text(unitName(option)) },
                    enabled = editable,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOfNotNull(extra) + chips).forEach { value ->
                FilterChip(
                    selected = value == current,
                    onClick = { onChange(value.toStored()) },
                    label = { Text(quantityText(value)) },
                    enabled = editable,
                )
            }
            FilterChip(
                selected = stored == null,
                onClick = { onChange(null) },
                label = { Text(stringResource(R.string.shopping_quantity_none)) },
                enabled = editable,
            )
        }
    }
}
