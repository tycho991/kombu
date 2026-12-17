package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.joined
import io.github.tycho991.kombu.ui.shopping.quantityText

/**
 * The sheet that puts a recipe's ingredients on a shopping list (spec recipe-shopping, design D5): the servings or
 * the planned meals it includes and leaves out, the list chooser or a notice without a list, one row per ingredient
 * with its quantity and hints, and the add button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeShoppingSheet(state: RecipeShoppingUiState, actions: RecipeShoppingActions) {
    // Fully open, so that the add button never starts below the screen.
    BusyWhile()
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.recipe_shopping_action), style = MaterialTheme.typography.titleLarge)
            state.servings?.let {
                Text(pluralStringResource(R.plurals.recipe_shopping_servings, it, it))
            }
            MealsLine(R.string.recipe_shopping_meals, state.meals)
            MealsLine(R.string.recipe_shopping_without_recipe, state.withoutRecipe)
            MealsLine(R.string.recipe_shopping_recipe_missing, state.recipeMissing)
            ListChooser(state, actions.onChoose)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(state.rows, key = { it.name }) { row ->
                    IngredientRow(row, row.name in state.selected, state.onList[row.name], actions.onToggle)
                }
            }
            val count = state.rows.count { it.name in state.selected }
            Button(
                onClick = actions.onAdd,
                enabled = state.canAdd,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(pluralStringResource(R.plurals.recipe_shopping_add, count, count))
            }
        }
    }
}

/** The planned [meals] the sheet includes or leaves out, after the text [label]; nothing without meals. */
@Composable
private fun MealsLine(label: Int, meals: List<String>) {
    if (meals.isEmpty()) return
    val names = meals.joinToString(stringResource(R.string.list_separator_comma))
    Text(stringResource(label, names), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ListChooser(state: RecipeShoppingUiState, onChoose: (Long) -> Unit) {
    if (state.lists.isEmpty()) {
        Text(stringResource(R.string.recipe_shopping_no_list), style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text(stringResource(R.string.recipe_shopping_lists), style = MaterialTheme.typography.labelLarge)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.lists.forEach { list ->
            FilterChip(
                selected = list.localId == state.list?.localId,
                onClick = { onChoose(list.localId) },
                label = { Text(list.name ?: stringResource(R.string.lists_unnamed)) },
            )
        }
    }
}

@Composable
private fun IngredientRow(row: RecipeRow, selected: Boolean, onList: ShoppingItem?, onToggle: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle(row.name) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = selected, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge)
            val hints = listOfNotNull(
                onList?.let { item ->
                    item.quantity?.let { stringResource(R.string.recipe_shopping_on_list_quantity, quantityText(it)) }
                        ?: stringResource(R.string.recipe_shopping_on_list)
                },
                if (row.staple) stringResource(R.string.recipe_shopping_staple) else null,
            )
            if (hints.isNotEmpty()) {
                Text(
                    joined(hints),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        row.ingredient.quantity?.let { Text(quantityText(it), style = MaterialTheme.typography.bodyMedium) }
    }
}
