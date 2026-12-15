package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.CatalogRoom
import io.github.tycho991.kombu.ui.BusyWhile

/**
 * The rooms of the starter catalog to choose from, each with its number of chores; [onStart] gets the chosen ones
 * (spec "Starting from the catalog").
 */
@Composable
internal fun CatalogPicker(rooms: List<CatalogRoom>, onStart: (List<CatalogRoom>) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.catalog_title)) },
        text = {
            Column(Modifier.heightIn(max = MAX_HEIGHT.dp).verticalScroll(rememberScrollState())) {
                rooms.forEach { room ->
                    val checked = room.name in chosen
                    ListItem(
                        headlineContent = { Text(room.name) },
                        supportingContent = {
                            Text(pluralStringResource(R.plurals.catalog_chores, room.chores.size, room.chores.size))
                        },
                        trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                        modifier = Modifier.toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { chosen = if (it) chosen + room.name else chosen - room.name },
                        ),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onStart(rooms.filter { it.name in chosen }) }, enabled = chosen.isNotEmpty()) {
                Text(stringResource(R.string.catalog_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.household_cancel)) } },
    )
}

private const val MAX_HEIGHT = 420
