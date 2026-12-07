package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import kotlinx.coroutines.flow.first

/** The test tag of the field for a new category. */
internal const val NEW_CATEGORY_TAG = "new_category"

/** The test tag of the category grid. */
internal const val CATEGORY_GRID_TAG = "category_grid"

/** The grid has exactly this many rows (spec "Two rows of the category grid"). */
private const val ROWS = 2

/** The gap between the two rows. */
private val ROW_GAP = 8.dp

/** The gap between columns when they all fit. */
private val GAP = 12.dp

/** The smallest gap between columns when the last visible one is cut. */
private val MIN_GAP = 8.dp

/** The size of one cell of the grid, a touch target of its own. */
private val CELL = 48.dp

/** The size of the symbol inside a cell, leaving room for the ring of the chosen one. */
private val SYMBOL = 40.dp

/** The width of the ring around the chosen category. */
private val RING = 3.dp

/**
 * The category of the item details (design D5 of item-details-redesign): the chosen category at the end of the
 * heading, the grid of [choices] in two rows, a button for a new category, which shows a field below the grid, and a
 * button to manage categories. Tapping a symbol calls [onChoose], adding a new category [onNew], the gear [onManage].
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
        val cells = choices.map(GridCell::Category) + GridCell.New + GridCell.Manage
        TwoRowGrid(cells, chosenCell = choices.indexOfFirst { it.chosen }) { cell ->
            when (cell) {
                is GridCell.Category -> CategoryCell(cell.choice, editable) { onChoose(cell.choice) }

                GridCell.New -> RoundAction(
                    R.drawable.ic_more_horiz,
                    stringResource(R.string.shopping_category_new),
                    editable,
                ) { adding = !adding }

                GridCell.Manage -> RoundAction(
                    R.drawable.ic_settings,
                    stringResource(R.string.shopping_category_manage),
                    enabled = true,
                ) { onManage() }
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

/**
 * The [cells], drawn by [content], in two rows, filled column by column, that scroll sideways when they do not fit
 * (design D5 of item-details-redesign, spec "Two rows of the category grid"). Then the gap between the columns is
 * chosen so that the last visible column is cut by about half. When it opens, the grid scrolls to the column of
 * [chosenCell], if there is one and it is out of view.
 */
@Composable
private fun TwoRowGrid(cells: List<GridCell>, chosenCell: Int, content: @Composable (GridCell) -> Unit) {
    val columns = cells.chunked(ROWS)
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(CATEGORY_GRID_TAG)) {
        val gap = columnGap(maxWidth, columns.size)
        LaunchedEffect(Unit) {
            if (chosenCell < 0) return@LaunchedEffect
            val step = with(density) { (CELL + gap).roundToPx() }
            val start = chosenCell / ROWS * step
            val width = with(density) { maxWidth.roundToPx() }
            if (start + with(density) { CELL.roundToPx() } > width) {
                val max = snapshotFlow { scroll.maxValue }.first { it > 0 }
                scroll.scrollTo(start.coerceAtMost(max))
            }
        }
        Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap)) {
            columns.forEach { column ->
                Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) { column.forEach { content(it) } }
            }
        }
    }
}

/** One cell of the category grid: a category or one of the two buttons after them. */
private sealed interface GridCell {
    /** The category [choice]. */
    data class Category(val choice: CategoryChoice) : GridCell

    /** The button for a new category. */
    data object New : GridCell

    /** The button to manage categories. */
    data object Manage : GridCell
}

/**
 * The gap between [count] columns in [width]: the usual one when they all fit, else the one that shows whole
 * columns and half of the next, but never less than [MIN_GAP].
 */
internal fun columnGap(width: Dp, count: Int): Dp {
    if (count * CELL.value + (count - 1) * GAP.value <= width.value) return GAP
    val shown = ((width - CELL / 2) / (CELL + MIN_GAP)).toInt().coerceAtLeast(1)
    return ((width - CELL / 2 - CELL * shown) / shown).coerceAtLeast(MIN_GAP)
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
