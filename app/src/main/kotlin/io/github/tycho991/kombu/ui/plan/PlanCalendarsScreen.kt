package io.github.tycho991.kombu.ui.plan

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
import io.github.tycho991.kombu.data.meals.AvailableCalendar
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.sharing.ShareButton
import io.github.tycho991.kombu.ui.sharing.ShareNowDialog
import io.github.tycho991.kombu.ui.shopping.Notice

/** The plan calendar choice with its view model (spec "Choosing the plan calendar"). */
@Composable
fun PlanCalendarsRoute(
    viewModel: PlanCalendarsViewModel,
    onBack: () -> Unit,
    onShare: (String, String?) -> Unit,
    onShareNew: (String, String?) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onBack() }
    LaunchedEffect(viewModel) { viewModel.shown() }
    PlanCalendarsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onChoose = { viewModel.choose(it.calendar) },
        onCreate = { viewModel.create(it) },
        onStop = { viewModel.stop() },
        onAnswer = viewModel::answer,
        onDismissCreateFailed = viewModel::dismissCreateFailed,
        sharing = PlanCalendarSharing(
            onShare = {
                viewModel.sharing()
                onShare(it.calendar.href.toString(), it.calendar.name)
            },
            onShareNew = { onShareNew(it.href, it.name) },
            onDismissShareNow = viewModel::dismissShareNow,
        ),
    )
}

/** What the user can do about sharing on the plan calendar choice (design D4 of list-sharing). */
data class PlanCalendarSharing(
    /** Opens the share screen of a calendar the account owns. */
    val onShare: (AvailableCalendar) -> Unit = {},
    /** Opens the share screen of the calendar just created, in place of this screen. */
    val onShareNew: (PlanCalendar) -> Unit = {},
    /** Leaves the calendar just created unshared. */
    val onDismissShareNow: () -> Unit = {},
)

/** The account's calendars with the chosen one marked, "Create calendar" and "Stop using" (design D8 of meal-plan). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // The screen takes its state and one callback per action.
fun PlanCalendarsScreen(
    state: PlanCalendarsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onChoose: (AvailableCalendar) -> Unit,
    onCreate: (String) -> Unit,
    onStop: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onDismissCreateFailed: () -> Unit,
    sharing: PlanCalendarSharing = PlanCalendarSharing(),
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.plan_calendars_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.plan_calendars_back))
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

                // Without the account's calendars nothing new can be chosen or created (spec "Choosing offline").
                state.loadError != null -> {
                    val message = if (state.loadError == NextcloudError.Unreachable) {
                        R.string.plan_calendars_offline
                    } else {
                        R.string.plan_calendars_error
                    }
                    Notice(stringResource(message), stringResource(R.string.plan_calendars_retry), onRetry)
                    if (state.current != null) StopItem(onStop)
                }

                else -> Calendars(state, onChoose, onCreate = { creating = true }, onStop, sharing.onShare)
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
    if (state.createFailed) {
        BusyWhile()
        AlertDialog(
            onDismissRequest = onDismissCreateFailed,
            text = { Text(stringResource(R.string.plan_calendars_create_failed)) },
            confirmButton = {
                TextButton(
                    onClick = onDismissCreateFailed,
                ) { Text(stringResource(R.string.slot_times_ok)) }
            },
        )
    }
    state.pending?.let { pending -> ConfirmDialog(pending, onAnswer) }
    state.created?.let { ShareNow(it, sharing) }
}

/** Offers to share the calendar just created (design D4 of list-sharing). */
@Composable
private fun ShareNow(calendar: PlanCalendar, sharing: PlanCalendarSharing) {
    ShareNowDialog(
        name = calendar.name ?: stringResource(R.string.plan_calendars_unnamed),
        onShare = { sharing.onShareNew(calendar) },
        onDismiss = sharing.onDismissShareNow,
    )
}

@Composable
private fun Calendars(
    state: PlanCalendarsUiState,
    onChoose: (AvailableCalendar) -> Unit,
    onCreate: () -> Unit,
    onStop: () -> Unit,
    onShare: (AvailableCalendar) -> Unit,
) {
    LazyColumn {
        item {
            Text(
                stringResource(
                    if (state.calendars.isEmpty()) R.string.plan_calendars_none else R.string.plan_calendars_intro,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        items(state.calendars, key = { it.calendar.href.toString() }) { available ->
            CalendarItem(available, onChoose, onShare = { onShare(available) })
        }
        item {
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.plan_calendars_create)) },
                leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                modifier = Modifier.clickable(onClick = onCreate),
            )
            if (state.current != null) StopItem(onStop)
        }
    }
}

@Composable
private fun CalendarItem(available: AvailableCalendar, onChoose: (AvailableCalendar) -> Unit, onShare: () -> Unit) {
    val calendar = available.calendar
    val name = calendar.name ?: stringResource(R.string.plan_calendars_unnamed)
    val notes = listOfNotNull(
        stringResource(R.string.plan_calendars_read_only).takeIf { !calendar.writable },
    )
    ListItem(
        headlineContent = {
            SharedName(name, calendar.owned, calendar.ownerName, calendar.sharedByMe)
        },
        supportingContent = if (notes.isEmpty()) null else ({ Text(notes.joinToString(" · ")) }),
        leadingContent = {
            Box(
                Modifier.size(COLOR_DOT.dp).clip(CircleShape)
                    .background(calendar.color?.let { Color(it) } ?: MaterialTheme.colorScheme.outline),
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Not on read-only calendars such as the contact birthdays (spec sharing, "Sharing a list from
                // Kombu").
                if (calendar.owned && calendar.writable) ShareButton(name, onShare)
                RadioButton(selected = available.chosen, onClick = null)
            }
        },
        modifier = Modifier.selectable(
            selected = available.chosen,
            role = Role.RadioButton,
            onClick = { if (!available.chosen) onChoose(available) },
        ),
    )
}

@Composable
private fun StopItem(onStop: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.plan_calendars_stop)) },
        leadingContent = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
        modifier = Modifier.clickable(onClick = onStop),
    )
}

/** Asks for the name of a new plan calendar; the default name comes from resources (design D8 of meal-plan). */
@Composable
private fun CreateDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    val default = stringResource(R.string.plan_calendars_default_name)
    var name by rememberSaveable { mutableStateOf(default) }
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_calendars_create_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.plan_calendars_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.plan_calendars_create_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_calendars_cancel)) } },
    )
}

/** Reports the meals whose changes would be lost and waits for the user (spec "Pending changes"). */
@Composable
private fun ConfirmDialog(pending: PendingChoice, onAnswer: (Boolean) -> Unit) {
    val stop = pending is PendingChoice.Stop
    BusyWhile()
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = {
            Text(stringResource(if (stop) R.string.plan_calendars_stop_title else R.string.plan_calendars_change_title))
        },
        text = { Text(pluralStringResource(R.plurals.plan_calendars_pending, pending.count, pending.count)) },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }) {
                Text(
                    stringResource(
                        if (stop) R.string.plan_calendars_confirm_stop else R.string.plan_calendars_confirm_change,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onAnswer(false) },
            ) { Text(stringResource(R.string.plan_calendars_cancel)) }
        },
    )
}

private const val COLOR_DOT = 16
