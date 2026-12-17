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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit

/** The test tag of the field for a typed quantity. */
internal const val QUANTITY_ENTRY_TAG = "quantity_entry"

/** The units offered after tapping the center of the wheel, in this order; `null` is a count ("pieces"). */
private val UNITS: List<ShoppingUnit?> = listOf(null) + ShoppingUnit.entries

/**
 * The quantity of the item details (spec "Setting a quantity with a wheel", "The unit and typed quantities"): the
 * chosen quantity at the end of the heading, a wheel over the positions of [editor] with the unit under its center,
 * and, after tapping the center, the units and a field for a typed quantity. While the editor suggests a quantity,
 * the wheel rests at it faded, and the first tap on it chooses it (design D6 of smarter-quantities). Every change
 * goes to [onEdit] as an edit of the details as they are then, so that a late callback never brings back older
 * values.
 */
@Composable
internal fun QuantitySection(
    editor: ItemDetailsEditor,
    editable: Boolean,
    onEdit: ((ItemDetailsEditor) -> ItemDetailsEditor) -> Unit,
) {
    var entryOpen by rememberSaveable { mutableStateOf(false) }
    val heading = editor.quantity?.let { quantityText(it) } ?: stringResource(R.string.shopping_quantity_empty)
    val unit = unitName(editor.unit)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.shopping_item_quantity), style = MaterialTheme.typography.labelLarge)
            Text(heading, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        QuantityWheel(
            labels = editor.positions.map { step ->
                step?.let { numberText(it) } ?: stringResource(R.string.shopping_quantity_wheel_none)
            },
            position = editor.position,
            faded = editor.suggesting,
            unit = unit,
            unitOpen = entryOpen && editable,
            label = stringResource(R.string.shopping_item_quantity),
            // Where the heading names no unit or another one (no quantity, a count, unreadable text), the screen
            // reader hears the wheel's unit here.
            description = when {
                editor.suggesting -> stringResource(
                    R.string.shopping_quantity_suggested,
                    quantityText(checkNotNull(editor.suggested)),
                )

                headingLacksWheelUnit(editor) -> stringResource(
                    R.string.shopping_quantity_state_with_unit,
                    heading,
                    unit,
                )

                else -> heading
            },
            unitAction = stringResource(R.string.shopping_quantity_choose_unit),
            enabled = editable,
            onChoose = { position -> onEdit { it.slide(position) } },
            // The first tap on a suggestion takes it; the next one opens the units (design D6 of smarter-quantities).
            onCenterTap = {
                if (editor.suggesting) onEdit { it.slide(it.position) } else entryOpen = !entryOpen
            },
        )
        if (entryOpen && editable) QuantityEntry(editor, onEdit)
    }
}

/** The units and the field for a typed quantity, shown after tapping the center of the wheel. */
@Composable
private fun QuantityEntry(editor: ItemDetailsEditor, onEdit: ((ItemDetailsEditor) -> ItemDetailsEditor) -> Unit) {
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
            onValueChange = { text -> onEdit { it.type(text) } },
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
                    onClick = { onEdit { it.chooseUnit(option) } },
                    label = { Text(unitName(option)) },
                )
            }
        }
    }
}

/** Whether the quantity heading of [editor] names no unit, or another one than the wheel's. */
private fun headingLacksWheelUnit(editor: ItemDetailsEditor): Boolean =
    editor.unit == null || editor.quantity?.let(ShoppingQuantity::parse)?.unit != editor.unit
