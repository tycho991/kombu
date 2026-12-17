package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.ChoreValues
import io.github.tycho991.kombu.data.tasks.defaultDue
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.plan.utcDate
import io.github.tycho991.kombu.ui.plan.utcMillis
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle

/**
 * The sheet that adds or edits a chore (spec "Adding a chore" and "Editing and deleting a chore", design D8 of
 * fixed-month-and-anytime-chores): name, room with the rooms in use offered, how the chore is planned (an interval as
 * number and unit, chosen months, or anytime), effort, and when it is next due. Without a date set here, the chore
 * gets the one of [defaultDue]; an anytime chore has none. [onDelete] is `null` for a new chore; [onTag], which makes a
 * tag for the chore (spec chore-tags, "Making a tag"), is `null` for a new chore and a one-off task. [onDone], which
 * ticks the chore off (spec "Ticking off without a swipe"), is `null` for a new chore and in a read-only list.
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
    onTag: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var room by rememberSaveable { mutableStateOf(initial.room) }
    var choice by rememberSaveable { mutableStateOf(initial.choice) }
    var effort by rememberSaveable { mutableStateOf(initial.effort) }
    var dueDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val plan = choice.plan
    val schedule = choice.schedule
    val due = dueDay?.let(LocalDate::ofEpochDay)?.takeIf { plan != PlanKind.ANYTIME }
    val shownDue = due ?: schedule?.let { defaultDue(chore?.schedule, chore?.due, it, today) }
    BusyWhile()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (chore == null) R.string.chore_new else R.string.chore_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            // Ticking off closes the sheet, so it waits until changes are saved or undone (R2).
            DoneButton(onDone, enabled = initial.isShownBy(name, room, choice, effort, dueDay))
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
            PlanFields(choice, onChange = { choice = it })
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
            if (plan != PlanKind.ANYTIME) {
                DueFields(shownDue, today, onDueNow = { dueDay = today.toEpochDay() }, onPick = { picking = true })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (schedule != null) {
                            val values = ChoreValues(name.trim(), room.trim().ifEmpty { null }, schedule, effort, due)
                            onSave(values)
                        }
                    },
                    enabled = name.isNotBlank() && schedule != null,
                ) { Text(stringResource(R.string.chore_save)) }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.chore_delete)) }
                }
                if (onTag != null) {
                    // Making a tag closes the sheet, so it waits until changes are saved or undone.
                    val unchanged = initial.isShownBy(name, room, choice, effort, dueDay)
                    TextButton(onClick = onTag, enabled = unchanged) { Text(stringResource(R.string.tag_make)) }
                }
            }
        }
    }
    if (picking && plan != PlanKind.ANYTIME) {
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

/** "Done", which ticks an existing chore off (design D4 of room-tiles); nothing without [onDone]. */
@Composable
private fun DoneButton(onDone: (() -> Unit)?, enabled: Boolean) {
    if (onDone == null) return
    FilledTonalButton(onClick = onDone, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.chore_done))
    }
}

/** The choice of how the chore is planned, with the fields of the chosen kind (design D8). */
@Composable
private fun PlanFields(choice: PlanChoice, onChange: (PlanChoice) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PlanKind.entries.forEachIndexed { index, each ->
            SegmentedButton(
                selected = choice.plan == each,
                onClick = { onChange(choice.copy(plan = each)) },
                shape = SegmentedButtonDefaults.itemShape(index, PlanKind.entries.size),
                label = { Text(planText(each)) },
            )
        }
    }
    when (choice.plan) {
        PlanKind.EVERY -> IntervalFields(
            count = choice.count,
            onCount = { onChange(choice.copy(count = it)) },
            unit = choice.unit,
            onUnit = { onChange(choice.copy(unit = it)) },
            error = choice.schedule == null,
        )

        PlanKind.MONTHS -> MonthChips(choice.months, onChange = { onChange(choice.copy(months = it)) })

        PlanKind.ANYTIME -> Text(
            stringResource(R.string.chore_anytime_hint),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The interval as a count field and the unit's choice; [error] marks a count out of range. */
@Composable
private fun IntervalFields(
    count: String,
    onCount: (String) -> Unit,
    unit: IntervalUnit,
    onUnit: (IntervalUnit) -> Unit,
    error: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = count,
            onValueChange = { typed -> onCount(typed.filter(Char::isDigit).take(COUNT_DIGITS)) },
            label = { Text(stringResource(R.string.chore_every)) },
            singleLine = true,
            isError = error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(COUNT_WIDTH.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            IntervalUnit.entries.forEachIndexed { index, each ->
                SegmentedButton(
                    selected = unit == each,
                    onClick = { onUnit(each) },
                    shape = SegmentedButtonDefaults.itemShape(index, IntervalUnit.entries.size),
                    label = { Text(unitText(each)) },
                )
            }
        }
    }
}

/** When the chore is next due, [shownDue], with the buttons that set it to [today] or pick a date. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DueFields(shownDue: LocalDate?, today: LocalDate, onDueNow: () -> Unit, onPick: () -> Unit) {
    Text(
        shownDue?.let { stringResource(R.string.chore_next_due, dueText(it, today)) }.orEmpty(),
        style = MaterialTheme.typography.bodyLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onDueNow) { Text(stringResource(R.string.chore_due_now)) }
        OutlinedButton(onClick = onPick) { Text(stringResource(R.string.chore_pick_date)) }
    }
}

/**
 * The twelve months as chips in rows of up to six, labeled with the short names of the app language (R5), and a
 * request for at least one month while none is chosen (spec "Months without a choice").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthChips(months: Set<Month>, onChange: (Set<Month>) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            maxItemsInEachRow = MONTHS_PER_ROW,
        ) {
            Month.entries.forEach { month ->
                val chosen = month in months
                FilterChip(
                    selected = chosen,
                    onClick = { onChange(if (chosen) months - month else months + month) },
                    label = {
                        Text(
                            month.getDisplayName(TextStyle.SHORT_STANDALONE, locale),
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (months.isEmpty()) {
            Text(
                stringResource(R.string.chore_months_none),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuePicker(initial: LocalDate, onChoose: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial.utcMillis())
    BusyWhile()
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
private const val MONTHS_PER_ROW = 6
private const val COUNT_WIDTH = 96
