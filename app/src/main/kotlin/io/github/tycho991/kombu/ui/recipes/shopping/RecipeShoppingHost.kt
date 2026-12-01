package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R

/**
 * Shows the sheet of [viewModel] while it is open, and after adding the message in [snackbars] whose action calls
 * [onOpenList] (spec recipe-shopping, "After adding", design D6).
 */
@Composable
fun RecipeShoppingHost(viewModel: RecipeShoppingViewModel, snackbars: SnackbarHostState, onOpenList: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.open) {
        RecipeShoppingSheet(
            state,
            RecipeShoppingActions(
                onChoose = viewModel::choose,
                onToggle = viewModel::toggle,
                onAdd = viewModel::add,
                onDismiss = viewModel::dismiss,
            ),
        )
    }
    val added = state.added
    val name = added?.list?.name ?: stringResource(R.string.lists_unnamed)
    val count = added?.count ?: 0
    val message = pluralStringResource(R.plurals.recipe_shopping_added, count, count, name)
    val action = stringResource(R.string.recipe_shopping_open)
    LaunchedEffect(added) {
        if (added != null) {
            val result = snackbars.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Long)
            viewModel.messageShown()
            if (result == SnackbarResult.ActionPerformed) onOpenList()
        }
    }
}
