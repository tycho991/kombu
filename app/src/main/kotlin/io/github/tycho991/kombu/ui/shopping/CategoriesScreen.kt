package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.CategoryEditResult
import io.github.tycho991.kombu.data.tasks.sameCategory
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.ui.BusyWhile

/** The test tag of the field in the rename dialog. */
internal const val RENAME_FIELD_TAG = "rename_category"

/** The category screen with its view model (design D8 of item-details-redesign). */
@Composable
fun CategoriesRoute(viewModel: CategoriesViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CategoriesScreen(
        state = state,
        actions = CategoriesActions(
            onBack = onBack,
            onRename = viewModel::rename,
            onRemove = viewModel::remove,
            onSetHidden = viewModel::setHidden,
            onEndResult = viewModel::endResult,
            onEndRefusal = viewModel::endRefusal,
        ),
    )
}

/** What the user can do on the category screen. */
data class CategoriesActions(
    val onBack: () -> Unit = {},
    /** Renames the first category to the second one in the whole list. */
    val onRename: (String, String) -> Unit = { _, _ -> },
    /** Removes the category from every item of the list, after the user confirmed it. */
    val onRemove: (String) -> Unit = {},
    /** Hides the group from the grid on this device when `true`, shows it again when `false`. */
    val onSetHidden: (CatalogGroup, Boolean) -> Unit = { _, _ -> },
    val onEndResult: (CategoryEditResult.Done, Int) -> Unit = { _, _ -> },
    val onEndRefusal: (Int) -> Unit = {},
)

/**
 * The categories of a list (spec "Managing the categories of a list"): its own categories with their item counts and
 * actions to rename and remove them, and the catalog groups with a switch each to hide them from the grid.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(state: CategoriesUiState, actions: CategoriesActions, modifier: Modifier = Modifier) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    ResultSnackbar(state, actions, snackbars)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.categories_title))
                        state.list?.let {
                            Text(
                                stringResource(R.string.categories_list, it.name.orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.lists_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        CategoriesList(
            state = state,
            onRename = { renaming = it },
            onRemove = { removing = it },
            onSetHidden = actions.onSetHidden,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
    renaming?.let { name ->
        RenameDialog(name, state, onDismiss = { renaming = null }) { to ->
            renaming = null
            actions.onRename(name, to)
        }
    }
    removing?.let { name ->
        RemoveDialog(name, state, onDismiss = { removing = null }) {
            removing = null
            actions.onRemove(name)
        }
    }
}

/** The own categories and the groups of the screen. */
@Composable
private fun CategoriesList(
    state: CategoriesUiState,
    onRename: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSetHidden: (CatalogGroup, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier) {
        item { SectionHeader(stringResource(R.string.categories_own)) }
        item {
            val note = if (state.editable) R.string.categories_own_note else R.string.categories_read_only
            Note(stringResource(note))
        }
        if (state.own.isEmpty()) item { Note(stringResource(R.string.categories_own_none)) }
        items(state.own, key = { "own:${it.name}" }) { own ->
            OwnCategoryRow(own, state.editable, onRename = { onRename(own.name) }, onRemove = { onRemove(own.name) })
        }
        item { HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
        item { SectionHeader(stringResource(R.string.categories_groups)) }
        item { Note(stringResource(R.string.categories_groups_note)) }
        items(state.groups, key = { "group:${it.group}" }) { row ->
            ListItem(
                leadingContent = { CategoryBadge(CategoryLook.Group(row.group), row.name, done = false) },
                headlineContent = { Text(row.name) },
                trailingContent = {
                    Switch(checked = !row.hidden, onCheckedChange = { onSetHidden(row.group, !it) })
                },
            )
        }
    }
}

/** Asks before [name] is removed from every item of the list, naming how many items have it. */
@Composable
private fun RemoveDialog(name: String, state: CategoriesUiState, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val count = state.own.firstOrNull { it.name == name }?.items ?: 0
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(pluralStringResource(R.plurals.categories_remove_question, count, count, name)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.categories_remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.categories_cancel)) } },
    )
}

/** One own category with its item count, and its actions when the list may be written. */
@Composable
private fun OwnCategoryRow(own: OwnCategory, editable: Boolean, onRename: () -> Unit, onRemove: () -> Unit) {
    ListItem(
        leadingContent = { CategoryBadge(categoryLook(own.name, null), own.name, done = false) },
        headlineContent = { Text(own.name) },
        supportingContent = { Text(pluralStringResource(R.plurals.categories_items, own.items, own.items)) },
        trailingContent = if (editable) {
            {
                Row {
                    IconButton(onClick = onRename) {
                        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.categories_rename))
                    }
                    IconButton(onClick = onRemove) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.categories_remove))
                    }
                }
            }
        } else {
            null
        },
    )
}

/** Asks for the new name of [name], and says when it names another category already, so both become one. */
@Composable
private fun RenameDialog(name: String, state: CategoriesUiState, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var to by rememberSaveable(name) { mutableStateOf(name) }
    val existing = (state.own.map { it.name } + state.groups.map { it.name })
        .firstOrNull { !sameCategory(it, name) && sameCategory(it, to.trim()) }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categories_rename_title, name)) },
        text = {
            OutlinedTextField(
                value = to,
                onValueChange = { to = it },
                singleLine = true,
                supportingText = existing?.let { { Text(stringResource(R.string.categories_rename_merge, it)) } },
                modifier = Modifier.testTag(RENAME_FIELD_TAG),
            )
        },
        confirmButton = {
            TextButton(onClick = { onRename(to) }, enabled = to.isNotBlank() && to.trim() != name) {
                Text(stringResource(R.string.categories_rename))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.categories_cancel)) } },
    )
}

/** Points out the outcome of a rename or removal, or why it was refused, once. */
@Composable
private fun ResultSnackbar(state: CategoriesUiState, actions: CategoriesActions, snackbars: SnackbarHostState) {
    val result = state.result
    val changed = result?.let { pluralStringResource(R.plurals.categories_changed, it.changed, it.changed) }
    val leftOut = result?.takeIf { it.leftOut > 0 }?.let {
        pluralStringResource(R.plurals.categories_left_out, it.leftOut, it.leftOut)
    }
    val message = when {
        changed != null && leftOut != null -> stringResource(R.string.categories_result_with_left_out, changed, leftOut)
        else -> changed
    }
    LaunchedEffect(result, state.resultNumber) {
        if (result != null && message != null) {
            snackbars.showSnackbar(message)
            actions.onEndResult(result, state.resultNumber)
        }
    }
    val refused = when (state.refused) {
        null -> null

        RefusalReason.READ_ONLY -> stringResource(R.string.categories_read_only)

        // The view model refuses only for these two reasons.
        else -> stringResource(R.string.shopping_list_gone)
    }
    LaunchedEffect(state.refused, state.refusalNumber) {
        if (refused != null) {
            snackbars.showSnackbar(refused)
            actions.onEndRefusal(state.refusalNumber)
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
