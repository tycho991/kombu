package io.github.tycho991.kombu.ui.recipes.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.SyncedPeriod
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.plan.longDate
import io.github.tycho991.kombu.ui.plan.slotName
import io.github.tycho991.kombu.ui.plan.utcDate
import io.github.tycho991.kombu.ui.plan.utcMillis
import java.time.LocalDate

/**
 * Shows the day and slot dialog of [viewModel] while it asks, and the messages in [snackbars]: after planning with
 * "Show", which calls [onShowPlan] with the day, and without a writable plan calendar with "Choose", which calls
 * [onChooseCalendar] (spec meal-plan, "Planning from the recipe view").
 */
@Composable
fun PlanRecipeHost(
    viewModel: PlanRecipeViewModel,
    snackbars: SnackbarHostState,
    onShowPlan: (LocalDate) -> Unit,
    onChooseCalendar: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    state.asking?.let { recipe ->
        PlanRecipeDialog(recipe, state.today, onPlan = viewModel::plan, onDismiss = viewModel::dismiss)
    }
    val planned = state.planned
    val plannedMessage = planned?.let {
        stringResource(R.string.recipe_plan_done, it.title, slotName(it.slot), longDate(it.date))
    }
    val show = stringResource(R.string.recipe_plan_show)
    LaunchedEffect(planned) {
        if (planned != null && plannedMessage != null) {
            val result = snackbars.showSnackbar(plannedMessage, actionLabel = show, duration = SnackbarDuration.Long)
            viewModel.messageShown()
            if (result == SnackbarResult.ActionPerformed) onShowPlan(planned.date)
        }
    }
    val refused = state.refused
    val refusedMessage = refused?.let {
        stringResource(
            when (it) {
                NoPlanReason.NO_CALENDAR -> R.string.recipe_plan_no_calendar
                NoPlanReason.READ_ONLY -> R.string.recipe_plan_read_only
                NoPlanReason.GONE -> R.string.plan_gone
            },
        )
    }
    val choose = stringResource(R.string.recipe_plan_choose)
    LaunchedEffect(refused) {
        if (refused != null && refusedMessage != null) {
            val result = snackbars.showSnackbar(refusedMessage, actionLabel = choose, duration = SnackbarDuration.Long)
            viewModel.messageShown()
            if (result == SnackbarResult.ActionPerformed) onChooseCalendar()
        }
    }
}

/** A date picker limited to the synced period with today preset, the slots with dinner preset, and the servings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanRecipeDialog(
    recipe: RecipeToPlan,
    today: LocalDate,
    onPlan: (LocalDate, MealSlot) -> Unit,
    onDismiss: () -> Unit,
) {
    val period = remember(today) { SyncedPeriod.firstDay(today)..SyncedPeriod.endDay(today).minusDays(1) }
    val dates = rememberDatePickerState(
        initialSelectedDateMillis = today.utcMillis(),
        yearRange = period.start.year..period.endInclusive.year,
        selectableDates = remember(period) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcDate(utcTimeMillis) in period

                override fun isSelectableYear(year: Int): Boolean = year in period.start.year..period.endInclusive.year
            }
        },
    )
    var slot by rememberSaveable { mutableStateOf(MealSlot.DINNER) }
    // Not DatePickerDialog: its fixed height leaves no room for the slots below the calendar. One scrolling column
    // keeps the calendar, the slots and the buttons apart on any screen.
    BusyWhile()
    BasicAlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = DatePickerDefaults.shape,
            color = DatePickerDefaults.colors().containerColor,
            tonalElevation = DatePickerDefaults.TonalElevation,
            modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = DIALOG_WIDTH.dp),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DatePicker(
                    state = dates,
                    title = {
                        Text(
                            stringResource(R.string.recipe_plan_title, recipe.name),
                            modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                        )
                    },
                    showModeToggle = false,
                )
                SlotChoice(slot, recipe.servings) { slot = it }
                Row(Modifier.align(Alignment.End).padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.recipe_plan_cancel)) }
                    TextButton(onClick = { dates.selectedDateMillis?.let { onPlan(utcDate(it), slot) } }) {
                        Text(stringResource(R.string.recipe_plan_confirm))
                    }
                }
            }
        }
    }
}

/** The meal slots with [slot] chosen, and the [servings] the meal is planned for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotChoice(slot: MealSlot, servings: Int?, onChoose: (MealSlot) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MealSlot.entries.forEach { option ->
                FilterChip(
                    selected = option == slot,
                    onClick = { onChoose(option) },
                    label = { Text(slotName(option)) },
                )
            }
        }
        servings?.let {
            Text(
                pluralStringResource(R.plurals.recipe_plan_servings, it, it),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private const val DIALOG_WIDTH = 360
