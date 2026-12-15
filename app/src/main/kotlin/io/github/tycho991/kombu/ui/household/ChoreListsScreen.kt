package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.AvailableList
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.sharing.ShareButton
import io.github.tycho991.kombu.ui.sharing.ShareNowDialog
import io.github.tycho991.kombu.ui.shopping.Notice

/** The chore list choice with its view model (spec "Choosing the chore list"). */
@Composable
fun ChoreListsRoute(
    viewModel: ChoreListsViewModel,
    onBack: () -> Unit,
    onShare: (String, String?) -> Unit,
    onShareNew: (String, String?) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onBack() }
    LaunchedEffect(viewModel) { viewModel.shown() }
    ChoreListsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onChoose = { viewModel.choose(it.list) },
        onCreate = { viewModel.create(it) },
        onStop = { viewModel.stop() },
        onAnswer = viewModel::answer,
        onDismissNotice = viewModel::dismissNotice,
        sharing = ChoreListSharing(
            onShare = {
                viewModel.sharing()
                onShare(it.list.href.toString(), it.list.name)
            },
            onShareNew = { list -> onShareNew(list.href, list.name) },
            onDismissShareNow = viewModel::dismissShareNow,
        ),
    )
}

/** What the user can do about sharing on the chore list choice (design D4 of list-sharing). */
data class ChoreListSharing(
    /** Opens the share screen of a list the account owns. */
    val onShare: (AvailableList) -> Unit = {},
    /** Opens the share screen of the list just created, in place of this screen. */
    val onShareNew: (LocalTaskList) -> Unit = {},
    /** Leaves the list just created unshared. */
    val onDismissShareNow: () -> Unit = {},
)

/**
 * The account's task lists with the chore list marked and the lists used for shopping shown as such, "Create list"
 * and "Stop using" (design D12 of household-chores).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // The screen takes its state and one callback per action.
fun ChoreListsScreen(
    state: ChoreListsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onChoose: (AvailableList) -> Unit,
    onCreate: (String) -> Unit,
    onStop: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onDismissNotice: () -> Unit,
    sharing: ChoreListSharing = ChoreListSharing(),
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.chore_lists_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.household_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                // Without the account's lists nothing new can be chosen or created (spec "Choosing offline").
                state.loadError != null -> {
                    val message = if (state.loadError == NextcloudError.Unreachable) {
                        R.string.chore_lists_offline
                    } else {
                        R.string.chore_lists_error
                    }
                    Notice(stringResource(message), stringResource(R.string.chore_lists_retry), onRetry)
                    if (state.current != null) StopItem(onStop)
                }

                else -> Lists(state, onChoose, onCreate = { creating = true }, onStop, sharing.onShare)
            }
        }
    }
    if (creating) {
        CreateDialog(
            onCreate = {
                creating = false
                onCreate(it)
            },
            onDismiss = { creating = false },
        )
    }
    val notice = when {
        state.createFailed -> R.string.chore_lists_create_failed
        state.usedForShopping -> R.string.chore_lists_used_for_shopping_notice
        else -> null
    }
    if (notice != null) {
        BusyWhile()
        AlertDialog(
            onDismissRequest = onDismissNotice,
            text = { Text(stringResource(notice)) },
            confirmButton = { TextButton(onClick = onDismissNotice) { Text(stringResource(R.string.household_ok)) } },
        )
    }
    state.pending?.let { pending -> ConfirmDialog(pending, onAnswer) }
    state.created?.let { ShareNow(it, sharing) }
}

/** Offers to share the list just created (design D4 of list-sharing). */
@Composable
private fun ShareNow(list: LocalTaskList, sharing: ChoreListSharing) {
    ShareNowDialog(
        name = list.name ?: stringResource(R.string.lists_unnamed),
        onShare = { sharing.onShareNew(list) },
        onDismiss = sharing.onDismissShareNow,
    )
}

@Composable
private fun Lists(
    state: ChoreListsUiState,
    onChoose: (AvailableList) -> Unit,
    onCreate: () -> Unit,
    onStop: () -> Unit,
    onShare: (AvailableList) -> Unit,
) {
    LazyColumn {
        item {
            Text(
                stringResource(if (state.lists.isEmpty()) R.string.chore_lists_none else R.string.chore_lists_intro),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        items(state.lists, key = { it.list.href.toString() }) { available ->
            ListRow(available, onChoose, onShare = { onShare(available) })
        }
        item {
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.chore_lists_create)) },
                leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                modifier = Modifier.clickable(onClick = onCreate),
            )
            if (state.current != null) StopItem(onStop)
        }
    }
}

@Composable
private fun ListRow(available: AvailableList, onChoose: (AvailableList) -> Unit, onShare: () -> Unit) {
    val list = available.list
    val name = list.name ?: stringResource(R.string.lists_unnamed)
    val chosen = available.usedFor == TaskListPurpose.CHORES
    val shopping = available.usedFor == TaskListPurpose.SHOPPING
    val notes = listOfNotNull(
        stringResource(R.string.chore_lists_used_for_shopping).takeIf { shopping },
        stringResource(R.string.chore_lists_read_only).takeIf { !list.writable },
    )
    ListItem(
        headlineContent = {
            SharedName(name, list.owned, list.ownerName, list.sharedByMe)
        },
        supportingContent = if (notes.isEmpty()) null else ({ Text(notes.joinToString(" · ")) }),
        leadingContent = {
            Box(
                Modifier.size(COLOR_DOT.dp).clip(CircleShape)
                    .background(list.color?.let { Color(it) } ?: MaterialTheme.colorScheme.outline),
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Not on read-only lists (spec sharing, "Sharing a list from Kombu").
                if (list.owned && list.writable) ShareButton(name, onShare)
                RadioButton(selected = chosen, onClick = null, enabled = !shopping)
            }
        },
        // A list used for shopping is not offered (spec "A shopping list is not offered").
        modifier = Modifier.selectable(
            selected = chosen,
            enabled = !shopping,
            role = Role.RadioButton,
            onClick = { if (!chosen) onChoose(available) },
        ),
    )
}

@Composable
private fun StopItem(onStop: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.chore_lists_stop)) },
        leadingContent = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
        modifier = Modifier.clickable(onClick = onStop),
    )
}

/** Asks for the name of a new chore list; the default name comes from resources. */
@Composable
private fun CreateDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    val default = stringResource(R.string.chore_lists_default_name)
    var name by rememberSaveable { mutableStateOf(default) }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chore_lists_create_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.chore_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.chore_lists_create_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.household_cancel)) } },
    )
}

/** Reports the tasks whose changes would be lost and waits for the user (spec "Pending changes"). */
@Composable
private fun ConfirmDialog(pending: PendingChoreList, onAnswer: (Boolean) -> Unit) {
    val stop = pending is PendingChoreList.Stop
    BusyWhile()
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = {
            Text(stringResource(if (stop) R.string.chore_lists_stop_title else R.string.chore_lists_change_title))
        },
        text = { Text(pluralStringResource(R.plurals.chore_lists_pending, pending.count, pending.count)) },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }) {
                Text(
                    stringResource(
                        if (stop) R.string.chore_lists_confirm_stop else R.string.chore_lists_confirm_change,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.household_cancel)) }
        },
    )
}

private const val COLOR_DOT = 16
