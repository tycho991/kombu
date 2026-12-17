package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.ui.AreaMenu
import io.github.tycho991.kombu.ui.AreaMenuEntry
import io.github.tycho991.kombu.ui.AreaSnackbarHost
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.rememberComingNotice
import io.github.tycho991.kombu.ui.sync.SyncPullBox
import io.github.tycho991.kombu.ui.sync.SyncStatusLight
import io.github.tycho991.kombu.ui.sync.SyncStatusSheet
import java.text.Collator

/** The shopping list with its view model (spec shopping-list). */
@Composable
fun ShoppingListRoute(
    viewModel: ShoppingListViewModel,
    onManageLists: () -> Unit,
    onOpenSettings: () -> Unit,
    onManageCategories: (Long) -> Unit,
    onOpenConflict: (Long) -> Unit,
    onSignInAgain: () -> Unit,
    storeTop: @Composable (LocalTaskList, Boolean, Boolean) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ShoppingListScreen(
        storeTop = storeTop,
        state = state,
        actions = ShoppingActions(
            onSelect = viewModel::select,
            onAdd = viewModel::add,
            onInput = viewModel::input,
            onToggle = viewModel::toggle,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onEndDeletion = viewModel::endDeletion,
            onEndDuplicate = viewModel::endDuplicate,
            onEndRefusal = viewModel::endRefusal,
            onSyncNow = viewModel::syncNow,
            onStopUsing = viewModel::stopUsing,
            onAnswerStop = viewModel::answerStop,
            onManageLists = onManageLists,
            onOpenSettings = onOpenSettings,
            onManageCategories = onManageCategories,
            onOpenConflict = onOpenConflict,
            onSignInAgain = onSignInAgain,
        ),
    )
}

/** What the user can do on the shopping list. */
data class ShoppingActions(
    val onSelect: (Long) -> Unit = {},
    /** Adds the typed text, or the chosen suggestion with the typed quantity; `false` when nothing was added. */
    val onAdd: (String, String?) -> Boolean = { _, _ -> true },
    /** Tells the input field's text and whether it is focused, for the suggestions. */
    val onInput: (String, Boolean) -> Unit = { _, _ -> },
    val onToggle: (ShoppingItem) -> Unit = {},
    /** Stores the details of the item: the values they opened with, then the edited ones. */
    val onSave: (ShoppingItem, ItemValues, ItemValues) -> Unit = { _, _, _ -> },
    val onDelete: (ShoppingItem) -> Unit = {},
    /** Ends a deletion: `true` brings the item back, `false` deletes it for good. */
    val onEndDeletion: (Boolean) -> Unit = {},
    /** Ends pointing out an item already on the list: `true` adds the offered quantity to it. */
    val onEndDuplicate: (Boolean) -> Unit = {},
    /** Ends pointing out a refused edit, once its notice was shown. */
    val onEndRefusal: (Refused) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onStopUsing: () -> Unit = {},
    /** Answers the confirmation to stop using a gone list. */
    val onAnswerStop: (Boolean) -> Unit = {},
    val onManageLists: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    /** Opens the categories of the list with this id (design D8 of item-details-redesign). */
    val onManageCategories: (Long) -> Unit = {},
    val onOpenConflict: (Long) -> Unit = {},
    val onSignInAgain: () -> Unit = {},
)

/**
 * The open list: the title with the status light at the top, the notices, the items and "Done", and the input field
 * with its suggestions at the bottom (design D2 of thumb-reach-layout).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(
    state: ShoppingUiState,
    actions: ShoppingActions,
    modifier: Modifier = Modifier,
    /** The store hint or line above the items of the open list and whether it is editable (spec store-detection). */
    storeTop: @Composable (LocalTaskList, Boolean, Boolean) -> Unit = { _, _, _ -> },
) {
    val snackbars = remember { SnackbarHostState() }
    var details by rememberSaveable { mutableStateOf<Long?>(null) }
    DeletionSnackbar(state, actions, snackbars)
    DuplicateSnackbar(state, actions, snackbars)
    RefusalSnackbar(state, actions, snackbars)
    val onComing = rememberComingNotice(snackbars)
    Scaffold(
        modifier = modifier,
        topBar = { ShoppingTopBar(state, actions) },
        // The bar's height grows with the keyboard and the suggestions, so the end of the list and "Done" stay
        // reachable above them (spec "Above the keyboard").
        bottomBar = {
            if (state.editable) {
                AddItemBar(state.suggestions, state.groupOrder, actions.onAdd, actions.onInput, onComing)
            }
        },
        snackbarHost = { AreaSnackbarHost(snackbars) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            Notices(state, actions)
            state.list?.takeIf { !state.loading }?.let { storeTop(it, state.editable, state.sortedFor != null) }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.list == null -> NoList(actions.onManageLists)

                // Pulling the items down syncs, also on a read-only or empty list (design D9 of shopping-list-layout).
                else -> SyncPullBox(
                    running = state.running,
                    onSyncNow = actions.onSyncNow,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Items(state, actions, onOpen = { item ->
                        if (item.conflict != null) actions.onOpenConflict(item.localId) else details = item.localId
                    })
                }
            }
        }
    }
    val open = details?.let { id -> (state.groups.flatMap { it.items } + state.done).firstOrNull { it.localId == id } }
    if (open != null) Details(open, state, actions, onClose = { details = null })
    StopDialog(state, actions)
}

/**
 * The details of the [open] item, with the unit given in advance and the category grid (design D4 and D5 of
 * item-details-redesign); [onClose] hides them.
 */
@Composable
private fun Details(open: ShoppingItem, state: ShoppingUiState, actions: ShoppingActions, onClose: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val collator = remember(locale) { Collator.getInstance(locale).apply { strength = Collator.PRIMARY } }
    // Taken once when the details open, like the unit, so that a sync meanwhile does not move the wheel.
    val suggestion = remember(open.localId) { likelyQuantity(open.summary, state.likelyQuantities, collator) }
    ItemDetailsSheet(
        item = open,
        unit = remember(open.localId) { presetUnit(open, state.everyList, collator, suggestion) },
        suggestion = suggestion,
        choicesFor = { current ->
            with(state) { categoryChoices(current, categories, hiddenGroups, catalog, groupOrder, collator) }
        },
        editable = state.editable,
        onSave = { opened, edited -> actions.onSave(open, opened, edited) },
        onDelete = {
            onClose()
            actions.onDelete(open)
        },
        onManageCategories = { actions.onManageCategories(open.listId) },
        onDismiss = onClose,
    )
}

/** Asks before a list with pending changes is stopped being used. */
@Composable
private fun StopDialog(state: ShoppingUiState, actions: ShoppingActions) {
    state.confirmStop?.let { count ->
        BusyWhile()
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

/**
 * The title with the menu of the chosen lists, and the area menu with "Manage lists" and the settings (spec "Switching
 * lists"; spec app-settings, "Settings from every area").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingTopBar(state: ShoppingUiState, actions: ShoppingActions) {
    var status by rememberSaveable { mutableStateOf(false) }
    TopAppBar(
        title = {
            // Without a chosen list there is nothing to switch to; the empty state offers "Manage lists" instead.
            if (state.lists.isEmpty()) {
                Text(stringResource(R.string.shopping_title))
            } else {
                ListSwitch(state, actions.onSelect)
            }
        },
        // The status light instead of a status line (design D7 of shopping-list-layout), then the area menu.
        actions = {
            if (state.list != null) SyncStatusLight(state.light, onClick = { status = true })
            AreaMenu(
                listOf(AreaMenuEntry(stringResource(R.string.lists_title), actions.onManageLists)),
                actions.onOpenSettings,
            )
        },
    )
    if (status && state.list != null) {
        SyncStatusSheet(
            light = state.light,
            lastSuccessAt = state.lastSuccessAt,
            onDismiss = { status = false },
            onSyncNow = actions.onSyncNow,
            onSignInAgain = actions.onSignInAgain,
        ) {
            val conflicts = state.counts?.conflicts ?: 0
            if (conflicts > 0) {
                Text(
                    pluralStringResource(R.plurals.shopping_conflicts, conflicts, conflicts),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The name of the open list, which opens the menu of the chosen lists (spec "Switching lists"). */
@Composable
private fun ListSwitch(state: ShoppingUiState, onSelect: (Long) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clickable { menu = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val list = state.list
            if (list == null) {
                Text(stringResource(R.string.shopping_title))
            } else {
                SharedName(
                    list.name ?: stringResource(R.string.shopping_title),
                    list.owned,
                    list.ownerName,
                    list.sharedByMe,
                    Modifier.weight(1f, fill = false),
                )
            }
            Icon(painterResource(R.drawable.ic_arrow_drop_down), stringResource(R.string.shopping_switch_list))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            state.lists.forEach { list ->
                DropdownMenuItem(
                    text = {
                        SharedName(
                            list.name ?: stringResource(R.string.lists_unnamed),
                            list.owned,
                            list.ownerName,
                            list.sharedByMe,
                        )
                    },
                    onClick = {
                        menu = false
                        onSelect(list.localId)
                    },
                )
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

/**
 * Points out an edit Kombu did not store, with its reason, and then clears it (design D3 of atomic-item-edits). It
 * has no action: there is nothing to undo, and an item in conflict is already marked in the list.
 */
@Composable
private fun RefusalSnackbar(state: ShoppingUiState, actions: ShoppingActions, snackbars: SnackbarHostState) {
    val refused = state.refused ?: return
    val message = stringResource(
        when (refused.reason) {
            RefusalReason.CONFLICT -> R.string.shopping_refused_conflict
            RefusalReason.READ_ONLY -> R.string.shopping_refused_read_only
            RefusalReason.LIST_GONE -> R.string.shopping_refused_list_gone
            RefusalReason.NOT_FOUND -> R.string.shopping_refused_not_found
        },
        refused.name,
    )
    LaunchedEffect(refused) {
        snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        actions.onEndRefusal(refused)
    }
}
