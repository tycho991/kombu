package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.ChoreValues
import io.github.tycho991.kombu.ui.plan.utcDate
import io.github.tycho991.kombu.ui.plan.utcMillis
import java.time.LocalDate

/**
 * The sheet that adds or edits a chore (spec "Adding a chore" and "Editing and deleting a chore"): name, room with the
 * rooms in use offered, interval as number and unit, effort, and when it is next due. Without a date set here, a new
 * chore is due one interval from [today], and an edited one keeps the day it was last done. [onDelete] is `null`
 * for a new chore.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
@Suppress("LongMethod", "LongParameterList") // One form with its fields; each field is a few lines.
internal fun ChoreSheet(
    initial: ChoreDraft,
    chore: Chore?,
    today: LocalDate,
    rooms: List<String>,
    onSave: (ChoreValues) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var room by rememberSaveable { mutableStateOf(initial.room) }
    var count by rememberSaveable { mutableStateOf(initial.count.toString()) }
    var unit by rememberSaveable { mutableStateOf(initial.unit) }
    var effort by rememberSaveable { mutableStateOf(initial.effort) }
    var dueDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val interval = count.toIntOrNull()?.takeIf { it in 1..ChoreInterval.MAX_COUNT }?.let { ChoreInterval(it, unit) }
    val due = dueDay?.let(LocalDate::ofEpochDay)
    val shownDue = due ?: interval?.let { nextDue(chore, it, today) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (chore == null) R.string.chore_new else R.string.chore_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.chore_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = room,
                onValueChange = { room = it },
                label = { Text(stringResource(R.string.chore_room)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (rooms.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rooms.forEach { known ->
                        FilterChip(selected = known == room.trim(), onClick = { room = known }, label = { Text(known) })
                    }
                }
            }
            Text(stringResource(R.string.chore_interval), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = count,
                    onValueChange = { typed -> count = typed.filter(Char::isDigit).take(COUNT_DIGITS) },
                    label = { Text(stringResource(R.string.chore_every)) },
                    singleLine = true,
                    isError = interval == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(COUNT_WIDTH.dp),
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    IntervalUnit.entries.forEachIndexed { index, each ->
                        SegmentedButton(
                            selected = unit == each,
                            onClick = { unit = each },
                            shape = SegmentedButtonDefaults.itemShape(index, IntervalUnit.entries.size),
                            label = { Text(unitText(each)) },
                        )
                    }
                }
            }
            Text(stringResource(R.string.chore_effort), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Effort.entries.forEachIndexed { index, each ->
                    SegmentedButton(
                        selected = effort == each,
                        onClick = { effort = each },
                        shape = SegmentedButtonDefaults.itemShape(index, Effort.entries.size),
                        label = { Text(effortText(each)) },
                    )
                }
            }
            Text(
                shownDue?.let { stringResource(R.string.chore_next_due, dueText(it, today)) }.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { dueDay = today.toEpochDay() },
                ) { Text(stringResource(R.string.chore_due_now)) }
                OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.chore_pick_date)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (interval != null) {
                            val values = ChoreValues(name.trim(), room.trim().ifEmpty { null }, interval, effort, due)
                            onSave(values)
                        }
                    },
                    enabled = name.isNotBlank() && interval != null,
                ) { Text(stringResource(R.string.chore_save)) }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.chore_delete)) }
                }
            }
        }
    }
    if (picking) {
        DuePicker(
            initial = shownDue ?: today,
            onChoose = {
                picking = false
                dueDay = it.toEpochDay()
            },
            onDismiss = { picking = false },
        )
    }
}

/** When the chore is next due without a date set in the sheet, as `ChoreRepository` computes it. */
private fun nextDue(chore: Chore?, interval: ChoreInterval, today: LocalDate): LocalDate {
    val oldInterval = chore?.interval
    val oldDue = chore?.due
    return when {
        oldDue != null && oldInterval == interval -> oldDue
        oldInterval != null && oldDue != null -> interval.next(oldInterval.lastDone(oldDue))
        oldDue != null -> oldDue
        else -> interval.next(today)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuePicker(initial: LocalDate, onChoose: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial.utcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { picker.selectedDateMillis?.let { onChoose(utcDate(it)) } }) {
                Text(stringResource(R.string.chore_pick_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.household_cancel)) } },
    ) {
        DatePicker(state = picker, showModeToggle = false)
    }
}

private const val COUNT_DIGITS = 4
private const val COUNT_WIDTH = 96
