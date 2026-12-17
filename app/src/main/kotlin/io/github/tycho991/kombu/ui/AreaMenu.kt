package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.tycho991.kombu.R

/** The test tag of the line between an area's own entries and "Settings". */
const val AREA_MENU_DIVIDER_TAG = "area-menu-divider"

/**
 * One entry of an area's overflow menu. An entry with [selected] is one of several choices: it shows a radio button
 * before its [label] and tells screen readers whether it is the chosen one.
 */
data class AreaMenuEntry(val label: String, val onClick: () -> Unit, val selected: Boolean? = null)

/**
 * The overflow menu at the right end of an area's top bar (spec app-settings, "Settings from every area"; design D1 of
 * settings-menu): the area's [entries] in their order, then a line and "Settings", always last. Choosing an entry
 * closes the menu first and runs the entry once, even when tapped twice.
 */
@Composable
fun AreaMenu(entries: List<AreaMenuEntry>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.area_menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val item = @Composable { entry: AreaMenuEntry ->
                val selected = entry.selected
                DropdownMenuItem(
                    text = { Text(entry.label) },
                    leadingIcon = selected?.let { { RadioButton(selected = it, onClick = null) } },
                    onClick = {
                        // A second tap while the menu fades out would run the entry twice, e.g. open Settings twice.
                        if (open) {
                            open = false
                            entry.onClick()
                        }
                    },
                    modifier = if (selected == null) Modifier else Modifier.semantics { this.selected = selected },
                )
            }
            entries.forEach { item(it) }
            if (entries.isNotEmpty()) HorizontalDivider(Modifier.testTag(AREA_MENU_DIVIDER_TAG))
            item(AreaMenuEntry(stringResource(R.string.settings_title), onSettings))
        }
    }
}
