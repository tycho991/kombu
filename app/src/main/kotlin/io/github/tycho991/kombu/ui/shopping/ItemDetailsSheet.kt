package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/**
 * The details of one item (design D3 of shopping-list): its name, its quantity as chips (design D4 of
 * shopping-quantities), its category from the ones in use or a new one, and "Delete". The changes are stored when
 * the sheet closes; [onSave] gets the name, the category and the quantity in its stored form.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailsSheet(
    item: ShoppingItem,
    categories: List<String>,
    editable: Boolean,
    onSave: (String, String?, String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(item.localId) { mutableStateOf(item.summary) }
    var category by rememberSaveable(item.localId) { mutableStateOf(item.category.orEmpty()) }
    var quantity by rememberSaveable(item.localId) { mutableStateOf(item.quantity) }
    val close = {
        if (editable) onSave(name, category, quantity)
        onDismiss()
    }
    // Fully open, so that "Delete" and "Done" never start below the screen.
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.shopping_item_name)) },
                singleLine = true,
                enabled = editable,
                modifier = Modifier.fillMaxWidth(),
            )
            QuantityChips(quantity, editable, onChange = { quantity = it })
            CategoryField(category, categories, editable, onChange = { category = it })
            if (item.uploadError == TaskUploadError.READ_ONLY) {
                Text(
                    stringResource(R.string.shopping_not_uploaded_explained),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (editable) {
                    TextButton(onClick = onDelete) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                        Text(stringResource(R.string.shopping_delete), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Button(onClick = close) { Text(stringResource(R.string.shopping_item_done)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryField(value: String, categories: List<String>, editable: Boolean, onChange: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val offered = categories.filter { it.contains(value.trim(), ignoreCase = true) && it != value }
    ExposedDropdownMenuBox(
        expanded = expanded && offered.isNotEmpty(),
        onExpandedChange = { expanded = it && editable },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onChange(it)
                expanded = true
            },
            label = { Text(stringResource(R.string.shopping_item_category)) },
            placeholder = { Text(stringResource(R.string.shopping_no_category)) },
            singleLine = true,
            enabled = editable,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && offered.isNotEmpty()) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, editable),
        )
        ExposedDropdownMenu(expanded = expanded && offered.isNotEmpty(), onDismissRequest = { expanded = false }) {
            offered.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
