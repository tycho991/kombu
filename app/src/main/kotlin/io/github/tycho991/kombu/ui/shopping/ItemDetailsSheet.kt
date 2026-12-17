package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import io.github.tycho991.kombu.ui.BusyWhile

/** The test tag of the content of the item details. */
internal const val DETAILS_TAG = "item_details"

/** The test tag of the delete button beside the name. */
internal const val DELETE_ITEM_TAG = "delete_item"

/** Keeps the editor across configuration changes and process death. */
private val EditorSaver = listSaver<ItemDetailsEditor, Any?>(
    save = { ItemDetailsEditor.save(it) },
    restore = { ItemDetailsEditor.restore(it) },
)

/**
 * The details of one item (design D3 of item-details-redesign, spec "Layout of the item details"): the name with a
 * delete button beside it, the quantity with its wheel in [unit] at first, resting at the [suggestion] while the item
 * has no quantity (design D5 of smarter-quantities), and the category grid made by
 * [choicesFor] for the chosen category. There is no button to finish: closing the sheet calls [onSave] with the
 * values the details opened with and the edited ones, all together (design D1 of atomic-item-edits), so that only what
 * the user changed is stored. The gear stores the details in the same way and then calls [onManageCategories].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemDetailsSheet(
    item: ShoppingItem,
    unit: ShoppingUnit?,
    suggestion: ShoppingQuantity?,
    choicesFor: (String?) -> List<CategoryChoice>,
    editable: Boolean,
    onSave: (opened: ItemValues, edited: ItemValues) -> Unit,
    onDelete: () -> Unit,
    onManageCategories: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The values when the details opened, kept apart from the editor: a sync may change the item meanwhile.
    val opened = rememberSaveable(item.localId, saver = EditorSaver) { ItemDetailsEditor.open(item, unit, suggestion) }
    var editor by rememberSaveable(item.localId, stateSaver = EditorSaver) { mutableStateOf(opened) }
    val close = {
        if (editable) onSave(opened.values, editor.values)
        onDismiss()
    }
    val choices = choicesFor(editor.category)
    // Fully open, so that the grid never starts below the screen.
    BusyWhile()
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag(DETAILS_TAG)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            NameRow(editor.name, editable, onName = { editor = editor.copy(name = it) }, onDelete = onDelete)
            QuantitySection(editor, editable, onEdit = { edit -> editor = edit(editor) })
            CategorySection(
                choices = choices,
                editable = editable,
                onChoose = { editor = editor.choose(it.name, it.chosen) },
                onNew = { name -> editor = editor.newCategory(name, choices.map { it.name }) },
                onManage = {
                    close()
                    onManageCategories()
                },
            )
            if (item.uploadError == TaskUploadError.READ_ONLY) {
                Text(
                    stringResource(R.string.shopping_not_uploaded_explained),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The name field with the delete button beside it, which only a list that may be written shows. */
@Composable
private fun NameRow(name: String, editable: Boolean, onName: (String) -> Unit, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            label = { Text(stringResource(R.string.shopping_item_name)) },
            singleLine = true,
            enabled = editable,
            modifier = Modifier.weight(1f),
        )
        if (editable) {
            FilledTonalIconButton(
                onClick = onDelete,
                shape = RoundedCornerShape(16.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.size(56.dp).testTag(DELETE_ITEM_TAG),
            ) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.shopping_delete))
            }
        }
    }
}
