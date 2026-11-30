package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem

/** The shopping list with its view model (spec shopping-list). */
@Composable
fun ShoppingListRoute(
    viewModel: ShoppingListViewModel,
    onManageLists: () -> Unit,
    onOpenConflict: (Long) -> Unit,
    onSignInAgain: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ShoppingListScreen(
        state = state,
        actions = ShoppingActions(
            onSelect = viewModel::select,
            onAdd = viewModel::add,
            onToggle = viewModel::toggle,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onEndDeletion = viewModel::endDeletion,
            onEndDuplicate = viewModel::endDuplicate,
            onSyncNow = viewModel::syncNow,
            onStopUsing = viewModel::stopUsing,
            onAnswerStop = viewModel::answerStop,
            onManageLists = onManageLists,
            onOpenConflict = onOpenConflict,
            onSignInAgain = onSignInAgain,
        ),
    )
}

/** What the user can do on the shopping list. */
data class ShoppingActions(
    val onSelect: (Long) -> Unit = {},
    val onAdd: (String) -> Boolean = { true },
    val onToggle: (ShoppingItem) -> Unit = {},
    val onSave: (ShoppingItem, String, String?, String?) -> Unit = { _, _, _, _ -> },
    val onDelete: (ShoppingItem) -> Unit = {},
    /** Ends a deletion: `true` brings the item back, `false` deletes it for good. */
    val onEndDeletion: (Boolean) -> Unit = {},
    /** Ends pointing out an item already on the list: `true` adds the offered quantity to it. */
    val onEndDuplicate: (Boolean) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onStopUsing: () -> Unit = {},
    /** Answers the confirmation to stop using a gone list. */
    val onAnswerStop: (Boolean) -> Unit = {},
    val onManageLists: () -> Unit = {},
    val onOpenConflict: (Long) -> Unit = {},
    val onSignInAgain: () -> Unit = {},
)

/** The open list: groups by category, "Done", the input field, the status line and the notices. */
@Composable
fun ShoppingListScreen(state: ShoppingUiState, actions: ShoppingActions, modifier: Modifier = Modifier) {
    val snackbars = remember { SnackbarHostState() }
    var details by rememberSaveable { mutableStateOf<Long?>(null) }
    DeletionSnackbar(state, actions, snackbars)
    DuplicateSnackbar(state, actions, snackbars)
    Scaffold(
        modifier = modifier,
        topBar = { ShoppingTopBar(state, actions) },
        bottomBar = { if (state.editable) AddItemBar(onAdd = actions.onAdd) },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.list != null) StatusLine(state, actions)
            Notices(state, actions)
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.list == null -> NoList(actions.onManageLists)

                else -> Items(state, actions, onOpen = { item ->
                    if (item.conflict != null) actions.onOpenConflict(item.localId) else details = item.localId
                })
            }
        }
    }
    val open = details?.let { id -> (state.groups.flatMap { it.items } + state.done).firstOrNull { it.localId == id } }
    if (open != null) {
        ItemDetailsSheet(
            item = open,
            categories = state.categories,
            editable = state.editable,
            onSave = { name, category, quantity -> actions.onSave(open, name, category, quantity) },
            onDelete = {
                details = null
                actions.onDelete(open)
            },
            onDismiss = { details = null },
        )
    }
    state.confirmStop?.let { count ->
        AlertDialog(
            onDismissRequest = { actions.onAnswerStop(false) },
            title = { Text(stringResource(R.string.lists_stop_title, state.list?.name.orEmpty())) },
            text = { Text(pluralStringResource(R.plurals.lists_stop_pending, count, count)) },
            confirmButton = {
                TextButton(
                    onClick = { actions.onAnswerStop(true) },
                ) { Text(stringResource(R.string.lists_stop_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { actions.onAnswerStop(false) },
                ) { Text(stringResource(R.string.lists_cancel)) }
            },
        )
    }
}

/** The title with the menu of chosen lists and "Manage lists" (spec "Switching lists"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingTopBar(state: ShoppingUiState, actions: ShoppingActions) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Box {
                Row(
                    Modifier.clickable { menu = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(state.list?.name ?: stringResource(R.string.shopping_title))
                    Icon(painterResource(R.drawable.ic_arrow_drop_down), stringResource(R.string.shopping_switch_list))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    state.lists.forEach { list ->
                        DropdownMenuItem(
                            text = { Text(list.name ?: stringResource(R.string.lists_unnamed)) },
                            onClick = {
                                menu = false
                                actions.onSelect(list.localId)
                            },
                        )
                    }
                    if (state.lists.isNotEmpty()) HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.lists_title)) },
                        onClick = {
                            menu = false
                            actions.onManageLists()
                        },
                    )
                }
            }
        },
    )
}

/** The input field that adds items; it stays ready for the next one (spec "Adding items"). */
@Composable
private fun AddItemBar(onAdd: (String) -> Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = { if (onAdd(text) || text.isBlank()) text = "" }
    Surface(tonalElevation = 3.dp, modifier = Modifier.imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.shopping_add_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = submit, enabled = text.isNotBlank()) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.shopping_add))
            }
        }
    }
}

/** Offers to undo a deletion for a few seconds (design D3). */
@Composable
private fun DeletionSnackbar(state: ShoppingUiState, actions: ShoppingActions, snackbars: SnackbarHostState) {
    val deleting = state.deleting ?: return
    val message = stringResource(R.string.shopping_deleted, deleting.summary)
    val undo = stringResource(R.string.shopping_undo)
    LaunchedEffect(deleting.localId) {
        val result = snackbars.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short)
        actions.onEndDeletion(result == SnackbarResult.ActionPerformed)
    }
}

/** Points out an item that is already on the list, offering to add the typed quantity where it adds up. */
@Composable
private fun DuplicateSnackbar(state: ShoppingUiState, actions: ShoppingActions, snackbars: SnackbarHostState) {
    val duplicate = state.duplicate ?: return
    val message = stringResource(R.string.shopping_already_listed, duplicate.summary)
    val add = state.addition?.let { stringResource(R.string.shopping_add_quantity, quantityText(it.typed)) }
    LaunchedEffect(duplicate.localId, add) {
        val result = snackbars.showSnackbar(message, actionLabel = add, duration = SnackbarDuration.Short)
        actions.onEndDuplicate(result == SnackbarResult.ActionPerformed)
    }
}
