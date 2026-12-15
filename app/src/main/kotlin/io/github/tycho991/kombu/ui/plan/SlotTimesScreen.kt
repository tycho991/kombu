package io.github.tycho991.kombu.ui.plan

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.ui.BusyWhile
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The meal-times screen with its view model (spec "Changing the slot times"). */
@Composable
fun SlotTimesRoute(viewModel: SlotTimesViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SlotTimesScreen(state, onBack = onBack, onSet = viewModel::set, onSave = viewModel::save)
}

/**
 * The three slot times. The owner of the plan calendar changes them and saves; for a shared calendar the times are
 * shown with the note that only the owner may change them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlotTimesScreen(
    state: SlotTimesUiState,
    onBack: () -> Unit,
    onSet: (MealSlot, LocalTime) -> Unit,
    onSave: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.slot_times_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.plan_calendars_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (state.editable) R.string.slot_times_intro else R.string.slot_times_not_owner),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            MealSlot.entries.forEach { slot ->
                val time = state.draft[slot] ?: return@forEach
                val name = slotName(slot)
                val change = stringResource(R.string.slot_times_change, name)
                ListItem(
                    headlineContent = { Text(name) },
                    trailingContent = { Text(timeText(time), style = MaterialTheme.typography.titleMedium) },
                    modifier = if (state.editable) {
                        Modifier.clickable(onClickLabel = change) { editing = slot }
                    } else {
                        Modifier
                    },
                )
            }
            Messages(state)
            if (state.editable) {
                Button(
                    onClick = onSave,
                    enabled = state.ordered != null && state.changed && !state.saving,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                ) { Text(stringResource(R.string.slot_times_save)) }
            }
        }
    }
    editing?.let { slot ->
        TimeDialog(
            initial = state.draft[slot] ?: LocalTime.NOON,
            onDone = { time ->
                editing = null
                onSet(slot, time)
            },
            onDismiss = { editing = null },
        )
    }
}

/** The order hint and why saving failed. */
@Composable
private fun Messages(state: SlotTimesUiState) {
    val message = when {
        state.editable && state.ordered == null -> R.string.slot_times_order
        state.error == SlotTimesError.UNREACHABLE -> R.string.slot_times_unreachable
        state.error == SlotTimesError.NOT_OWNER -> R.string.slot_times_not_owner
        state.error == SlotTimesError.FAILED -> R.string.slot_times_failed
        else -> null
    } ?: return
    Text(
        stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** A time entered with the keyboard, in the device's 12- or 24-hour format. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onDone: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimeInput(state = picker) },
        confirmButton = {
            TextButton(onClick = { onDone(LocalTime.of(picker.hour, picker.minute)) }) {
                Text(stringResource(R.string.slot_times_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.slot_times_cancel)) } },
    )
}

/** [time] in the locale's order and the device's 12- or 24-hour format, as the time dialog uses (R5). */
@Composable
internal fun timeText(time: LocalTime): String {
    val locale = LocalResources.current.configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    return time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}
