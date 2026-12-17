package io.github.tycho991.kombu.ui.household

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.CatalogChore
import io.github.tycho991.kombu.chores.CatalogRoom
import io.github.tycho991.kombu.chores.ChoreTagLink
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.ChoreRoom
import io.github.tycho991.kombu.data.tasks.ChoreValues
import io.github.tycho991.kombu.tags.NoTagWriter
import io.github.tycho991.kombu.tags.TagWriter
import io.github.tycho991.kombu.ui.AreaMenu
import io.github.tycho991.kombu.ui.AreaMenuEntry
import io.github.tycho991.kombu.ui.AreaSnackbarHost
import io.github.tycho991.kombu.ui.BottomInputBar
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.ComingFunction
import io.github.tycho991.kombu.ui.InputField
import io.github.tycho991.kombu.ui.InputSuggestions
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.TextAction
import io.github.tycho991.kombu.ui.plan.timeText
import io.github.tycho991.kombu.ui.rememberComingNotice
import io.github.tycho991.kombu.ui.shopping.RefusalReason
import io.github.tycho991.kombu.ui.shopping.Refused
import io.github.tycho991.kombu.ui.sync.SyncPullBox
import io.github.tycho991.kombu.ui.sync.SyncStatusLight
import io.github.tycho991.kombu.ui.sync.SyncStatusSheet

/**
 * The household area with its view model (spec household-chores); [onTop] says whether it is the screen on top, which
 * alone takes scanned tags.
 */
@Composable
fun HouseholdRoute(
    viewModel: HouseholdViewModel,
    onTop: Boolean,
    tagWriter: TagWriter,
    onChooseList: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenConflict: (Long) -> Unit,
    onFairness: () -> Unit,
    onSignInAgain: () -> Unit,
    onBack: (() -> Unit)?,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Only the household area on top takes scanned tags, not one that slides out or lies below during a back gesture
    // (design D2 of tag-scan-keeps-screens).
    LaunchedEffect(viewModel, onTop) { if (onTop) viewModel.takeRequests() }
    // Urgency counts from the current day, also when the area comes back after midnight.
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshDay()
        onPauseOrDispose {}
    }
    HouseholdScreen(
        state = state,
        tagWriter = tagWriter,
        actions = HouseholdActions(
            onInput = viewModel::input,
            onTick = viewModel::tick,
            onDismissSwipeHint = viewModel::dismissSwipeHint,
            onEndTick = viewModel::endTick,
            onAdd = viewModel::add,
            onChange = viewModel::change,
            onDelete = viewModel::delete,
            onRenameRoom = viewModel::renameRoom,
            onStartFromCatalog = viewModel::startFromCatalog,
            onEndRefusal = viewModel::endRefusal,
            onEndTagMessage = viewModel::endTagMessage,
            onRoomOpened = viewModel::roomOpened,
            onConfirmScan = viewModel::confirmScan,
            onCancelScan = viewModel::cancelScan,
            onSyncNow = viewModel::syncNow,
            onChooseList = onChooseList,
            onOpenSettings = onOpenSettings,
            onOpenConflict = onOpenConflict,
            onFairness = onFairness,
            onSignInAgain = onSignInAgain,
            onBack = onBack,
        ),
    )
}

/** What the user can do in the household area. */
data class HouseholdActions(
    val onInput: (String, Boolean) -> Unit = { _, _ -> },
    val onTick: (Chore) -> Unit = {},
    /** Dismisses the hint about swiping a chore for good (design D5 of room-tiles). */
    val onDismissSwipeHint: () -> Unit = {},
    /** Ends the undo offer of a tick: `true` takes it back. */
    val onEndTick: (TickNotice, Boolean) -> Unit = { _, _ -> },
    val onAdd: (ChoreValues) -> Unit = {},
    val onChange: (Chore, ChoreValues) -> Unit = { _, _ -> },
    val onDelete: (Chore) -> Unit = {},
    val onRenameRoom: (String?, String) -> Unit = { _, _ -> },
    val onStartFromCatalog: (List<CatalogRoom>) -> Unit = {},
    val onEndRefusal: (Refused) -> Unit = {},
    /** Ends showing what a scanned tag says (spec chore-tags). */
    val onEndTagMessage: (TagMessage) -> Unit = {},
    /** Tells that the room a scanned tag asked for is open. */
    val onRoomOpened: () -> Unit = {},
    /** Ticks off the chore asked about after a scan. */
    val onConfirmScan: (Chore) -> Unit = {},
    /** Drops the question about a scanned chore. */
    val onCancelScan: (Chore) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onChooseList: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenConflict: (Long) -> Unit = {},
    val onFairness: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
    /**
     * Leaves a household area opened above other screens; `null` on the area's root (design D5 of
     * tag-scan-keeps-screens).
     */
    val onBack: (() -> Unit)? = null,
)

/** The test tag value of the room without a name, which the open room is saved as. */
private const val NO_ROOM = ""

/**
 * What the household screen keeps open: a room, the chore sheet, the room renaming, the catalog picker and the sheet
 * that makes a tag.
 */
private class HouseholdPanels(openRoom: String?, renaming: Boolean, picking: Boolean, tag: TagTarget?) {
    /** The open room: `null` for the room list, [NO_ROOM] for the tasks without a room. */
    var openRoom by mutableStateOf(openRoom)
    var sheet by mutableStateOf<SheetRequest?>(null)
    var renaming by mutableStateOf(renaming)
    var picking by mutableStateOf(picking)
    var tag by mutableStateOf(tag)

    /** The open room among [rooms], or `null`. */
    fun room(rooms: List<ChoreRoom>): ChoreRoom? = openRoom?.let { key ->
        rooms.firstOrNull {
            (it.name ?: NO_ROOM) ==
                key
        }
    }

    companion object {
        /** Keeps the open room and dialogs across configuration changes; the chore sheet starts closed again. */
        val Saver: Saver<HouseholdPanels, Any> = listSaver(
            save = { listOf(it.openRoom, it.renaming, it.picking, it.tag?.name, it.tag?.link?.text) },
            restore = {
                val tag = (it[4] as String?)?.let(ChoreTagLink::parse)?.let { link -> TagTarget(it[3] as String, link) }
                HouseholdPanels(it[0] as String?, it[1] as Boolean, it[2] as Boolean, tag)
            },
        )
    }
}

/**
 * The rooms of the chore list, or one room's chores, with the status light at the top and the field that adds chores
 * at the bottom (design D12 of household-chores). Without a chore list, the area explains the chores and offers the
 * choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdScreen(
    state: HouseholdUiState,
    actions: HouseholdActions,
    modifier: Modifier = Modifier,
    tagWriter: TagWriter = NoTagWriter,
) {
    val snackbars = remember { SnackbarHostState() }
    val panels = rememberSaveable(saver = HouseholdPanels.Saver) { HouseholdPanels(null, false, false, null) }
    val room = panels.room(state.rooms)
    BackHandler(enabled = panels.openRoom != null) { panels.openRoom = null }
    TickSnackbar(state, actions, snackbars)
    RefusalSnackbar(state, actions, snackbars)
    TagSnackbar(state, actions, snackbars)
    // A scanned room tag opens its room and ends the renaming of another (spec chore-tags, "Scanning a room's tag").
    LaunchedEffect(state.roomToOpen) {
        state.roomToOpen?.let { name ->
            panels.renaming = false
            panels.openRoom = name
            actions.onRoomOpened()
        }
    }
    val onComing = rememberComingNotice(snackbars)
    Scaffold(
        modifier = modifier,
        topBar = {
            HouseholdTopBar(
                state = state,
                // The open room keeps its title also when its last task has left it.
                roomName = panels.openRoom?.let { key ->
                    if (key == NO_ROOM) stringResource(R.string.household_no_room) else key
                },
                actions = actions,
                onCloseRoom = { panels.openRoom = null },
                onRename = { panels.renaming = true },
                // The tasks without a room have no room tag (design D1 of chores-by-tag).
                onTag = panels.openRoom?.takeIf { it != NO_ROOM }?.let { name ->
                    { panels.tag = TagTarget(name, ChoreTagLink.Room(name)) }
                },
            )
        },
        bottomBar = {
            if (state.editable) {
                ChoreField(
                    suggestions = state.suggestions,
                    onInput = actions.onInput,
                    onAdd = { name -> panels.sheet = SheetRequest.New(name, null, room?.name) },
                    onChoose = { chosen -> panels.sheet = SheetRequest.New(chosen.name, chosen, room?.name) },
                    onComing = onComing,
                )
            }
        },
        snackbarHost = { AreaSnackbarHost(snackbars) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            HouseholdNotices(state, actions)
            HouseholdBody(state, actions, panels, room)
        }
    }
    HouseholdDialogs(state, actions, panels, room)
    panels.tag?.let { target -> TagSheet(target, tagWriter, onDismiss = { panels.tag = null }) }
    state.scanQuestion?.let { chore ->
        ScanQuestion(chore, state.today, { actions.onConfirmScan(chore) }, { actions.onCancelScan(chore) })
    }
}

@Composable
private fun HouseholdBody(
    state: HouseholdUiState,
    actions: HouseholdActions,
    panels: HouseholdPanels,
    room: ChoreRoom?,
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        state.list == null -> HouseholdIntro(actions.onChooseList)

        else -> SyncPullBox(running = state.running, onSyncNow = actions.onSyncNow, modifier = Modifier.fillMaxSize()) {
            val onOpen = { chore: Chore ->
                when {
                    chore.conflict != null -> actions.onOpenConflict(chore.localId)
                    state.editable -> panels.sheet = SheetRequest.Edit(chore.localId)
                }
            }
            if (panels.openRoom != null) {
                RoomChores(state, room?.chores.orEmpty(), actions.onTick, onOpen, actions.onDismissSwipeHint)
            } else {
                Rooms(state, onOpenRoom = { panels.openRoom = it ?: NO_ROOM }, onStart = { panels.picking = true })
            }
        }
    }
}

@Composable
private fun HouseholdDialogs(
    state: HouseholdUiState,
    actions: HouseholdActions,
    panels: HouseholdPanels,
    room: ChoreRoom?,
) {
    ChoreSheetFor(state, panels.sheet, actions, onDismiss = { panels.sheet = null }, onTag = { panels.tag = it })
    if (panels.renaming && room != null) {
        RenameDialog(
            current = room.name.orEmpty(),
            onRename = { name ->
                panels.renaming = false
                actions.onRenameRoom(room.name, name)
                panels.openRoom = name.trim()
            },
            onDismiss = { panels.renaming = false },
        )
    }
    if (panels.picking) {
        CatalogPicker(
            rooms = state.catalogRooms,
            onStart = { chosen ->
                panels.picking = false
                actions.onStartFromCatalog(chosen)
            },
            onDismiss = { panels.picking = false },
        )
    }
}

/** What the chore sheet was opened for. */
private sealed interface SheetRequest {
    /** A new chore named [name], prefilled from the catalog chore [from] or with the open room [room]. */
    data class New(val name: String, val from: CatalogChore?, val room: String?) : SheetRequest

    /** The chore [localId]. */
    data class Edit(val localId: Long) : SheetRequest
}

@Composable
private fun ChoreSheetFor(
    state: HouseholdUiState,
    request: SheetRequest?,
    actions: HouseholdActions,
    onDismiss: () -> Unit,
    onTag: (TagTarget) -> Unit,
) {
    when (request) {
        null -> Unit

        is SheetRequest.New -> ChoreSheet(
            initial = ChoreDraft.new(request.name, request.from, request.room),
            chore = null,
            today = state.today,
            rooms = state.roomNames,
            onSave = { values ->
                onDismiss()
                actions.onAdd(values)
            },
            onDelete = null,
            onDismiss = onDismiss,
        )

        is SheetRequest.Edit -> {
            val chore = state.rooms.flatMap { it.chores }.firstOrNull { it.localId == request.localId }
            // A chore the sync removed meanwhile keeps its sheet, so that saving points out that it is gone.
            val shown = remember(request.localId) { chore }
            if (shown != null) {
                ChoreSheet(
                    initial = ChoreDraft.of(shown),
                    chore = shown,
                    today = state.today,
                    rooms = state.roomNames,
                    onSave = { values ->
                        onDismiss()
                        actions.onChange(shown, values)
                    },
                    onDelete = {
                        onDismiss()
                        actions.onDelete(shown)
                    },
                    onDismiss = onDismiss,
                    // Tags are made only for chores, not for one-off tasks (spec chore-tags, "Making a tag").
                    onTag = shown.takeIf { !it.oneOff && it.uid.isNotEmpty() }?.let { chore ->
                        {
                            onDismiss()
                            onTag(TagTarget(chore.name, ChoreTagLink.Chore(chore.uid)))
                        }
                    },
                    // A chore in conflict opens the conflict view, not this sheet (design D4 of room-tiles).
                    onDone = {
                        onDismiss()
                        actions.onTick(shown)
                    }.takeIf { state.editable },
                )
            }
        }
    }
}

/**
 * The title with the list or room name, the fairness view, the status light (spec "Sync status") and the area menu
 * with the chore list choice and the settings (spec app-settings, "Settings from every area").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HouseholdTopBar(
    state: HouseholdUiState,
    roomName: String?,
    actions: HouseholdActions,
    onCloseRoom: () -> Unit,
    onRename: () -> Unit,
    onTag: (() -> Unit)?,
) {
    var status by rememberSaveable { mutableStateOf(false) }
    TopAppBar(
        title = {
            val list = state.list
            when {
                roomName != null -> Text(roomName)

                list != null -> SharedName(
                    list.name ?: stringResource(R.string.household_title),
                    list.owned,
                    list.ownerName,
                    list.sharedByMe,
                )

                else -> Text(stringResource(R.string.household_title))
            }
        },
        navigationIcon = {
            // An open room closes; otherwise a household area above other screens goes back.
            val back = if (roomName != null) onCloseRoom else actions.onBack
            val label = if (roomName != null) R.string.household_rooms else R.string.household_back
            back?.let {
                IconButton(onClick = it) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(label)) }
            }
        },
        actions = {
            if (roomName != null) RoomActions(onRename.takeIf { state.editable }, onTag)
            if (state.list != null) {
                IconButton(onClick = actions.onFairness) {
                    Icon(painterResource(R.drawable.ic_group), stringResource(R.string.fairness_title))
                }
                SyncStatusLight(state.light, onClick = { status = true })
            }
            AreaMenu(
                listOf(AreaMenuEntry(stringResource(R.string.household_choose_list), actions.onChooseList)),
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
                    pluralStringResource(R.plurals.household_conflicts, conflicts, conflicts),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * The field that adds chores (spec input-bar "Same input bar in every area"): typing suggests catalog chores not yet
 * in the list, and adding or choosing one opens the chore sheet (spec "Adding a chore").
 */
@Composable
private fun ChoreField(
    suggestions: List<CatalogChore>,
    onInput: (String, Boolean) -> Unit,
    onAdd: (String) -> Unit,
    onChoose: (CatalogChore) -> Unit,
    onComing: (ComingFunction) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val update = { newText: String, newFocused: Boolean ->
        text = newText
        focused = newFocused
        onInput(newText, newFocused)
    }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(text.trim())
            update("", focused)
        }
    }
    BottomInputBar(
        text = text,
        onText = { update(it, focused) },
        field = InputField(
            hint = stringResource(R.string.household_add_hint),
            leading = R.drawable.ic_add,
            textAction = TextAction(R.drawable.ic_arrow_upward, stringResource(R.string.household_add), submit),
            coming = listOf(ComingFunction.VOICE),
            onSubmit = submit,
        ),
        suggestions = InputSuggestions(
            rows = suggestions,
            label = stringResource(R.string.household_suggestions),
            key = { it.room + "/" + it.name },
            name = { it.name },
            leading = { Icon(painterResource(R.drawable.ic_cleaning_services), contentDescription = null) },
            onChoose = { chosen ->
                onChoose(chosen)
                update("", focused)
            },
        ),
        onComing = onComing,
        onFocus = { update(text, it) },
    )
}

/** Offers to undo the latest tick for a few seconds (spec "Ticking off a chore", scenario "Undo"). */
@Composable
private fun TickSnackbar(state: HouseholdUiState, actions: HouseholdActions, snackbars: SnackbarHostState) {
    val ticked = state.ticked ?: return
    val message = stringResource(R.string.household_ticked, ticked.name)
    val undo = stringResource(R.string.household_undo)
    LaunchedEffect(ticked) {
        var undone = false
        try {
            undone = snackbars.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short) ==
                SnackbarResult.ActionPerformed
        } finally {
            // Leaving the area, for the fairness view for example, ends the offer too, so that the tick is synced.
            actions.onEndTick(ticked, undone)
        }
    }
}

/** Says why a scanned tag ticked nothing off (spec chore-tags). */
@Composable
private fun TagSnackbar(state: HouseholdUiState, actions: HouseholdActions, snackbars: SnackbarHostState) {
    val shown = state.tagMessage ?: return
    val message = when (shown) {
        is TagMessage.JustDone -> when {
            shown.byYou -> stringResource(R.string.tag_just_done_by_you, shown.name, timeText(shown.at))
            shown.by != null -> stringResource(R.string.tag_just_done_by, shown.name, shown.by, timeText(shown.at))
            else -> stringResource(R.string.tag_just_done_elsewhere, shown.name, timeText(shown.at))
        }

        TagMessage.ChoreNotInList -> stringResource(R.string.tag_chore_not_in_list)

        is TagMessage.RoomNotInList -> stringResource(R.string.tag_room_not_in_list, shown.name)

        TagMessage.Unknown -> stringResource(R.string.tag_unknown)
    }
    LaunchedEffect(shown) {
        try {
            snackbars.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
        } finally {
            actions.onEndTagMessage(shown)
        }
    }
}

/** Points out an edit Kombu did not store, naming the chore and the reason (spec "Refused chore edits"). */
@Composable
private fun RefusalSnackbar(state: HouseholdUiState, actions: HouseholdActions, snackbars: SnackbarHostState) {
    val refused = state.refused ?: return
    val message = stringResource(
        when (refused.reason) {
            RefusalReason.CONFLICT -> R.string.household_refused_conflict
            RefusalReason.READ_ONLY -> R.string.household_refused_read_only
            RefusalReason.LIST_GONE -> R.string.household_refused_list_gone
            RefusalReason.NOT_FOUND -> R.string.household_refused_not_found
        },
        refused.name,
    )
    LaunchedEffect(refused) {
        snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        actions.onEndRefusal(refused)
    }
}

/** Asks for the new name of a room (spec "Renaming a room"). */
@Composable
private fun RenameDialog(current: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable(current) { mutableStateOf(current) }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.household_rename_room)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.chore_room)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onRename(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.household_rename))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.household_cancel)) } },
    )
}
