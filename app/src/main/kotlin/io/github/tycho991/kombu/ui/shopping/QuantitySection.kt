package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import kotlin.math.roundToInt

/** The test tag of the quantity slider. */
internal const val QUANTITY_SLIDER_TAG = "quantity_slider"

/** The test tag of the unit chip at the end of the slider. */
internal const val UNIT_CHIP_TAG = "unit_chip"

/** The test tag of the field for a typed quantity. */
internal const val QUANTITY_ENTRY_TAG = "quantity_entry"

/** The units offered after tapping the unit chip, in this order; `null` is a count ("pieces"). */
private val UNITS: List<ShoppingUnit?> = listOf(null) + ShoppingUnit.entries

/**
 * The quantity of the item details (spec "Setting a quantity with a slider", "The unit chip and typed quantities"):
 * the chosen quantity at the end of the heading, a slider over the steps of [editor]'s unit with the unit chip at its
 * end, and, after tapping the chip, the units and a field for a typed quantity. Every change goes to [onChange].
 */
@Composable
internal fun QuantitySection(editor: ItemDetailsEditor, editable: Boolean, onChange: (ItemDetailsEditor) -> Unit) {
    var entryOpen by rememberSaveable { mutableStateOf(false) }
    val heading = editor.quantity?.let { quantityText(it) } ?: stringResource(R.string.shopping_quantity_empty)
    val unit = unitName(editor.unit)
    val unitDescription = stringResource(R.string.shopping_quantity_unit, unit)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.shopping_item_quantity), style = MaterialTheme.typography.labelLarge)
            Text(heading, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Slider(
                    value = editor.position.toFloat(),
                    onValueChange = { onChange(editor.slide(it.roundToInt())) },
                    valueRange = 0f..editor.steps.size.toFloat(),
                    steps = editor.steps.size - 1,
                    enabled = editable,
                    modifier = Modifier
                        .testTag(QUANTITY_SLIDER_TAG)
                        .semantics { stateDescription = heading },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(R.string.shopping_quantity_slider_none),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(quantityText(editor.steps.last()), style = MaterialTheme.typography.labelSmall)
                }
            }
            FilterChip(
                selected = entryOpen,
                onClick = { entryOpen = !entryOpen },
                label = { Text(unit) },
                enabled = editable,
                modifier = Modifier
                    .testTag(UNIT_CHIP_TAG)
                    .semantics { contentDescription = unitDescription },
            )
        }
        if (entryOpen && editable) QuantityEntry(editor, onChange)
    }
}

/** The units and the field for a typed quantity, shown after tapping the unit chip. */
@Composable
private fun QuantityEntry(editor: ItemDetailsEditor, onChange: (ItemDetailsEditor) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = editor.typed,
            onValueChange = { onChange(editor.type(it)) },
            label = { Text(stringResource(R.string.shopping_quantity_entry)) },
            placeholder = { Text(stringResource(R.string.shopping_quantity_entry_example)) },
            isError = editor.unreadable,
            supportingText = if (editor.unreadable) {
                { Text(stringResource(R.string.shopping_quantity_unreadable)) }
            } else {
                null
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(QUANTITY_ENTRY_TAG),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UNITS.forEach { option ->
                FilterChip(
                    selected = option == editor.unit,
                    onClick = { onChange(editor.chooseUnit(option)) },
                    label = { Text(unitName(option)) },
                )
            }
        }
    }
}
