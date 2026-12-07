package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/** The test tag of the field for a new category. */
internal const val NEW_CATEGORY_TAG = "new_category"

/** The size of one cell of the grid, a touch target of its own. */
private val CELL = 48.dp

/** The size of the symbol inside a cell, leaving room for the ring of the chosen one. */
private val SYMBOL = 40.dp

/** The width of the ring around the chosen category. */
private val RING = 3.dp

/**
 * The category of the item details (design D5 of item-details-redesign): the chosen category at the end of the
 * heading, the grid of [choices], a button for a new category, which shows a field below the grid, and a button to
 * manage categories. Tapping a symbol calls [onChoose], adding a new category [onNew], the gear [onManage].
 */
@Composable
internal fun CategorySection(
    choices: List<CategoryChoice>,
    editable: Boolean,
    onChoose: (CategoryChoice) -> Unit,
    onNew: (String) -> Unit,
    onManage: () -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    val chosen = choices.firstOrNull { it.chosen }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.shopping_item_category), style = MaterialTheme.typography.labelLarge)
            Text(
                chosen?.name ?: stringResource(R.string.shopping_no_category),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEach { choice -> CategoryCell(choice, editable) { onChoose(choice) } }
            RoundAction(R.drawable.ic_more_horiz, stringResource(R.string.shopping_category_new), editable) {
                adding = !adding
            }
            RoundAction(R.drawable.ic_settings, stringResource(R.string.shopping_category_manage), enabled = true) {
                onManage()
            }
        }
        if (adding && editable) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.shopping_category_new)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag(NEW_CATEGORY_TAG),
                )
                Button(
                    onClick = {
                        onNew(newName)
                        newName = ""
                        adding = false
                    },
                    enabled = newName.isNotBlank(),
                ) { Text(stringResource(R.string.shopping_add)) }
            }
        }
    }
}

/** One category of the grid: its symbol, ringed in its own color when it is the chosen one. */
@Composable
private fun CategoryCell(choice: CategoryChoice, editable: Boolean, onClick: () -> Unit) {
    val ring = if (choice.chosen) {
        Modifier.border(RING, ringColor(choice.look), CircleShape)
    } else {
        Modifier
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(CELL)
            .then(ring)
            .selectable(selected = choice.chosen, enabled = editable, role = Role.RadioButton, onClick = onClick),
    ) {
        CategoryBadge(choice.look, choice.name, done = false, size = SYMBOL)
    }
}

/** The color of the ring around the chosen category: the color of its symbol. */
@Composable
private fun ringColor(look: CategoryLook): Color = when (look) {
    is CategoryLook.Group -> CategoryColors.groups.getValue(look.group).second
    is CategoryLook.Letter -> CategoryColors.letterPalette[look.colorIndex]
    CategoryLook.None -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** A round button at the end of the grid, with the symbol [icon] and the description [label]. */
@Composable
private fun RoundAction(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(CELL)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}
