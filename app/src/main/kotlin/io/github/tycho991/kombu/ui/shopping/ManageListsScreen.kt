package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.joined
import io.github.tycho991.kombu.ui.sharing.ShareButton
import io.github.tycho991.kombu.ui.sharing.ShareNowDialog

/** "Manage lists" with its view model (spec shopping-list, "Managing lists"). */
@Composable
fun ManageListsRoute(viewModel: ManageListsViewModel, onBack: () -> Unit, onShare: (String, String?) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.shown() }
    ManageListsScreen(
        state = state,
        actions = ManageListsActions(
            onBack = onBack,
            onToggle = viewModel::toggle,
            onCreate = viewModel::create,
            onRefresh = viewModel::refresh,
            onConfirmStop = viewModel::confirmStop,
            onCancelStop = viewModel::cancelStop,
            onDismissCreateFailed = viewModel::dismissCreateFailed,
            onShare = { row ->
                row.href?.let {
                    viewModel.sharing()
                    onShare(it, row.name)
                }
            },
            onShareNew = { list ->
                viewModel.dismissShareNow()
                viewModel.sharing()
                onShare(list.href, list.name)
            },
            onDismissShareNow = viewModel::dismissShareNow,
        ),
    )
}

/** What the user can do on "Manage lists". */
data class ManageListsActions(
    val onBack: () -> Unit = {},
    val onToggle: (ManagedList) -> Unit = {},
    val onCreate: (String) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onConfirmStop: () -> Unit = {},
    val onCancelStop: () -> Unit = {},
    val onDismissCreateFailed: () -> Unit = {},
    /** Opens the share screen of a list the account owns (spec sharing, "Sharing a list from Kombu"). */
    val onShare: (ManagedList) -> Unit = {},
    /** Opens the share screen of the list just created. */
    val onShareNew: (LocalTaskList) -> Unit = {},
    val onDismissShareNow: () -> Unit = {},
)

/** The account's task lists with their choice, a way to create one, and the confirmation to stop one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageListsScreen(state: ManageListsUiState, actions: ManageListsActions, modifier: Modifier = Modifier) {
    var creating by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lists_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.lists_back))
                    }
                },
            )
        },
        floatingActionButton = {
            if (!state.offline) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text(stringResource(R.string.lists_new)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.offline) {
                Notice(stringResource(R.string.lists_offline), stringResource(R.string.lists_retry), actions.onRefresh)
            }
            if (state.loading && state.lists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (state.lists.isEmpty()) {
                Text(
                    stringResource(R.string.lists_none),
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                LazyColumn {
                    items(state.lists, key = { it.local?.href ?: it.remote?.href.toString() }) { row ->
                        ListRow(row, onToggle = { actions.onToggle(row) }, onShare = { actions.onShare(row) })
                    }
                }
            }
        }
    }
    ManageListsDialogs(state, actions, creating, onCreatingChange = { creating = it })
}

/** The dialogs of "Manage lists": a new list, the confirmation to stop one, and a failed creation. */
@Composable
private fun ManageListsDialogs(
    state: ManageListsUiState,
    actions: ManageListsActions,
    creating: Boolean,
    onCreatingChange: (Boolean) -> Unit,
) {
    if (creating) {
        NewListDialog(
            onCreate = {
                onCreatingChange(false)
                actions.onCreate(it)
            },
            onDismiss = { onCreatingChange(false) },
        )
    }
    state.confirmStop?.let { (list, count) ->
        BusyWhile()
        AlertDialog(
            onDismissRequest = actions.onCancelStop,
            title = { Text(stringResource(R.string.lists_stop_title, list.name.orEmpty())) },
            text = { Text(pluralStringResource(R.plurals.lists_stop_pending, count, count)) },
            confirmButton = {
                TextButton(onClick = actions.onConfirmStop) { Text(stringResource(R.string.lists_stop_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = actions.onCancelStop,
                ) { Text(stringResource(R.string.lists_cancel)) }
            },
        )
    }
    state.created?.let { list ->
        ShareNowDialog(
            name = list.name ?: stringResource(R.string.lists_unnamed),
            onShare = { actions.onShareNew(list) },
            onDismiss = actions.onDismissShareNow,
        )
    }
    if (state.createFailed) {
        BusyWhile()
        AlertDialog(
            onDismissRequest = actions.onDismissCreateFailed,
            text = { Text(stringResource(R.string.lists_create_failed)) },
            confirmButton = {
                TextButton(onClick = actions.onDismissCreateFailed) { Text(stringResource(R.string.lists_ok)) }
            },
        )
    }
}

@Composable
private fun ListRow(row: ManagedList, onToggle: () -> Unit, onShare: () -> Unit) {
    val name = row.name ?: stringResource(R.string.lists_unnamed)
    val details = listOfNotNull(
        stringResource(R.string.lists_used_for_chores).takeIf { row.usedForChores },
        stringResource(R.string.lists_read_only).takeIf { row.readOnly },
        stringResource(R.string.lists_gone).takeIf { row.gone },
    )
    ListItem(
        headlineContent = {
            SharedName(name, row.owned, row.ownerName, row.sharedByMe)
        },
        supportingContent = if (details.isEmpty()) null else ({ Text(joined(details)) }),
        leadingContent = {
            Box(
                Modifier
                    .size(12.dp)
                    .background(row.color?.let(::Color) ?: MaterialTheme.colorScheme.outline, CircleShape),
            )
        },
        // The chore list is not offered for shopping (spec "The chore list is not a shopping list").
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.shareable) ShareButton(name, onShare)
                Checkbox(checked = row.chosen, onCheckedChange = { onToggle() }, enabled = !row.usedForChores)
            }
        },
    )
}

@Composable
private fun NewListDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lists_new)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.lists_new_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.lists_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lists_cancel)) } },
    )
}

/** A short notice with an action, shared by the shopping screens. */
@Composable
internal fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    ListItem(
        headlineContent = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        trailingContent = action?.let { label -> { TextButton(onClick = onAction) { Text(label) } } },
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    )
}
