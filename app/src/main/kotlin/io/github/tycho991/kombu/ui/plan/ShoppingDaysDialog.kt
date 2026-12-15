package io.github.tycho991.kombu.ui.plan

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.SyncedPeriod
import io.github.tycho991.kombu.ui.BusyWhile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Asks for the days whose planned meals go on a shopping list, within the synced period, from [today] to
 * [initialEnd] by default (design D9 of meal-plan).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShoppingDaysDialog(
    today: LocalDate,
    initialEnd: LocalDate,
    onChoose: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val period = remember(today) { SyncedPeriod.firstDay(today)..SyncedPeriod.endDay(today).minusDays(1) }
    val years = period.start.year..period.endInclusive.year
    val range = rememberDateRangePickerState(
        initialSelectedStartDateMillis = today.utcMillis(),
        initialSelectedEndDateMillis = initialEnd.utcMillis(),
        yearRange = years,
        selectableDates = remember(period) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcDate(utcTimeMillis) in period

                override fun isSelectableYear(year: Int): Boolean = year in years
            }
        },
    )
    val start = range.selectedStartDateMillis?.let(::utcDate)
    val end = range.selectedEndDateMillis?.let(::utcDate) ?: start
    BusyWhile()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { if (start != null && end != null) onChoose(start, end) }, enabled = start != null) {
                Text(stringResource(R.string.plan_shopping_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_calendars_cancel)) } },
    ) {
        DateRangePicker(
            state = range,
            title = {
                Text(
                    stringResource(R.string.plan_shopping_title),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                )
            },
            showModeToggle = false,
            modifier = Modifier.heightIn(max = MAX_HEIGHT.dp),
        )
    }
}

/** The start of [this] day in UTC, as the date pickers count. */
internal fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** The day of the date pickers' UTC [millis]. */
internal fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

private const val MAX_HEIGHT = 520
