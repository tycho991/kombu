package io.github.tycho991.kombu.ui.plan

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.PlannedMeal
import io.github.tycho991.kombu.ui.shopping.Notice
import io.github.tycho991.kombu.ui.sync.SyncPullBox
import io.github.tycho991.kombu.ui.sync.SyncStatusLight
import io.github.tycho991.kombu.ui.sync.SyncStatusSheet
import java.time.LocalDate

/** The week view with its view model (spec meal-plan, "Week view"). */
@Composable
fun PlanRoute(
    viewModel: PlanViewModel,
    onChooseCalendar: () -> Unit,
    onMealTimes: () -> Unit,
    onOpenConflict: (Long) -> Unit,
    onOpenRecipe: (Long, Int?) -> Unit,
    onSignInAgain: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PlanScreen(
        state = state,
        actions = PlanActions(
            onPreviousWeek = viewModel::previousWeek,
            onNextWeek = viewModel::nextWeek,
            onCurrentWeek = viewModel::currentWeek,
            onSyncNow = viewModel::syncNow,
            onAdd = viewModel::add,
            onOpen = viewModel::open,
            onCloseDetails = viewModel::closeDetails,
            onSave = viewModel::save,
            onRemove = viewModel::remove,
            onEndRemoval = viewModel::endRemoval,
            onEndRefusal = viewModel::endRefusal,
            onChooseCalendar = onChooseCalendar,
            onMealTimes = onMealTimes,
            onOpenConflict = onOpenConflict,
            onOpenRecipe = onOpenRecipe,
            onSignInAgain = onSignInAgain,
        ),
    )
}

/** What the user can do in the week view. */
data class PlanActions(
    val onPreviousWeek: () -> Unit = {},
    val onNextWeek: () -> Unit = {},
    val onCurrentWeek: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onAdd: (MealDraft) -> Unit = {},
    val onOpen: (PlannedMeal) -> Unit = {},
    val onCloseDetails: () -> Unit = {},
    val onSave: (PlannedMeal, MealDraft) -> Unit = { _, _ -> },
    val onRemove: (PlannedMeal) -> Unit = {},
    /** Ends the undo offer: `true` brings the meal back, `false` stores the removal. */
    val onEndRemoval: (Boolean) -> Unit = {},
    val onEndRefusal: (MealRefusal) -> Unit = {},
    val onChooseCalendar: () -> Unit = {},
    val onMealTimes: () -> Unit = {},
    val onOpenConflict: (Long) -> Unit = {},
    /** Opens the recipe with this local id, at the meal's servings if it has some. */
    val onOpenRecipe: (Long, Int?) -> Unit = { _, _ -> },
    val onSignInAgain: () -> Unit = {},
)

/** What the meal sheet is open for. */
sealed interface SheetTarget {
    /** A new meal in [slot] on [date]. */
    data class Add(val date: LocalDate, val slot: MealSlot) : SheetTarget

    /** The meal of [details]. */
    data class Edit(val details: MealDetails) : SheetTarget
}

/** The week view: title bar, week navigation, notices and the seven day cards (design D9 of meal-plan). */
@Composable
fun PlanScreen(state: PlanUiState, actions: PlanActions, modifier: Modifier = Modifier) {
    val snackbars = remember { SnackbarHostState() }
    var adding by rememberSaveable(stateSaver = SlotSaver) { mutableStateOf<Pair<LocalDate, MealSlot>?>(null) }
    RemovalSnackbar(state, actions, snackbars)
    RefusalSnackbar(state, actions, snackbars)
    Scaffold(
        modifier = modifier,
        topBar = { PlanTopBar(state, actions) },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.calendar == null -> Intro(actions.onChooseCalendar)

                else -> {
                    PlanNotices(state, actions)
                    WeekBar(state, actions)
                    SyncPullBox(running = state.running, onSyncNow = actions.onSyncNow, Modifier.fillMaxSize()) {
                        Week(state, actions, onAdd = { date, slot -> adding = date to slot })
                    }
                }
            }
        }
    }
    adding?.let { (date, slot) ->
        MealSheet(
            target = SheetTarget.Add(date, slot),
            recipes = state.recipes,
            today = state.today,
            editable = state.editable,
            onAdd = { draft ->
                adding = null
                actions.onAdd(draft)
            },
            onDismiss = { adding = null },
        )
    }
    state.details?.let { details ->
        MealSheet(
            target = SheetTarget.Edit(details),
            recipes = state.recipes,
            today = state.today,
            editable = state.editable,
            onSave = actions.onSave,
            onRemove = actions.onRemove,
            onOpenRecipe = { localId ->
                actions.onCloseDetails()
                actions.onOpenRecipe(localId, details.meal.servings)
            },
            onDismiss = actions.onCloseDetails,
        )
    }
}

/** The title with the week, the status light and the menu (design D9 of meal-plan). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanTopBar(state: PlanUiState, actions: PlanActions) {
    var menu by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf(false) }
    TopAppBar(
        title = {
            val days = state.days
            if (state.calendar != null && days.isNotEmpty()) {
                Text(
                    stringResource(R.string.plan_week_range, shortDate(days.first().date), shortDate(days.last().date)),
                )
            } else {
                Text(stringResource(R.string.plan_title))
            }
        },
        actions = {
            if (state.calendar != null) SyncStatusLight(state.light, onClick = { status = true })
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.plan_menu))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.plan_menu_calendar)) },
                        onClick = {
                            menu = false
                            actions.onChooseCalendar()
                        },
                    )
                    if (state.calendar != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.plan_menu_times)) },
                            onClick = {
                                menu = false
                                actions.onMealTimes()
                            },
                        )
                    }
                }
            }
        },
    )
    if (status && state.calendar != null) {
        SyncStatusSheet(
            light = state.light,
            lastSuccessAt = state.lastSuccessAt,
            onDismiss = { status = false },
            onSyncNow = actions.onSyncNow,
            onSignInAgain = actions.onSignInAgain,
        ) {
            if (state.conflicts > 0) {
                Text(
                    pluralStringResource(R.plurals.plan_conflicts, state.conflicts, state.conflicts),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The arrows to the previous and next week and the way back to the current one. */
@Composable
private fun WeekBar(state: PlanUiState, actions: PlanActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onPreviousWeek, enabled = state.canGoBack) {
            Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.plan_previous_week))
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = actions.onCurrentWeek, enabled = !state.isCurrentWeek) {
            Text(stringResource(R.string.plan_today))
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = actions.onNextWeek, enabled = state.canGoForward) {
            Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.plan_next_week))
        }
    }
}

/** The seven days; a horizontal swipe changes the week (design D9 of meal-plan). */
@Composable
private fun Week(state: PlanUiState, actions: PlanActions, onAdd: (LocalDate, MealSlot) -> Unit) {
    var dragged by remember { mutableStateOf(0f) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().pointerInput(state.canGoBack, state.canGoForward) {
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = {
                    val threshold = SWIPE_THRESHOLD_DP * density
                    when {
                        dragged > threshold && state.canGoBack -> actions.onPreviousWeek()
                        dragged < -threshold && state.canGoForward -> actions.onNextWeek()
                    }
                },
            ) { _, amount -> dragged += amount }
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
    ) {
        items(state.days, key = { it.date.toEpochDay() }) { day ->
            DayCard(
                day = day,
                editable = state.editable,
                onAdd = { slot -> onAdd(day.date, slot) },
                onOpen = { meal ->
                    if (meal.conflict != null) actions.onOpenConflict(meal.localId) else actions.onOpen(meal)
                },
            )
        }
    }
}

/** The plan before a calendar is chosen: what it is, and the way to choose one (spec "First open"). */
@Composable
private fun Intro(onChooseCalendar: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_calendar_month), contentDescription = null)
        Text(
            stringResource(R.string.plan_intro_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.plan_intro),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onChooseCalendar) { Text(stringResource(R.string.plan_menu_calendar)) }
    }
}

/** The notices for a read-only plan and a plan calendar gone from the account (spec "Read-only and gone"). */
@Composable
private fun PlanNotices(state: PlanUiState, actions: PlanActions) {
    val calendar = state.calendar ?: return
    when {
        calendar.state == PlanState.GONE -> Notice(
            stringResource(R.string.plan_gone),
            stringResource(R.string.plan_choose_another),
            actions.onChooseCalendar,
        )

        !calendar.writable -> Notice(stringResource(R.string.plan_read_only))
    }
}

/** Offers to undo a removal for a few seconds before it is stored (spec "Removing a meal"). */
@Composable
private fun RemovalSnackbar(state: PlanUiState, actions: PlanActions, snackbars: SnackbarHostState) {
    val removing = state.removing ?: return
    val message = stringResource(
        R.string.plan_removed,
        removing.title.ifBlank { stringResource(R.string.plan_untitled) },
    )
    val undo = stringResource(R.string.plan_undo)
    LaunchedEffect(removing.localId) {
        val result = snackbars.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short)
        actions.onEndRemoval(result == SnackbarResult.ActionPerformed)
    }
}

/** Points out an edit Kombu did not store, with its reason (spec "Refused meal edits are pointed out"). */
@Composable
private fun RefusalSnackbar(state: PlanUiState, actions: PlanActions, snackbars: SnackbarHostState) {
    val refused = state.refused ?: return
    val message = stringResource(
        when (refused.reason) {
            MealRefusalReason.CONFLICT -> R.string.plan_refused_conflict
            MealRefusalReason.READ_ONLY -> R.string.plan_refused_read_only
            MealRefusalReason.GONE -> R.string.plan_refused_gone
            MealRefusalReason.NOT_FOUND -> R.string.plan_refused_not_found
            MealRefusalReason.RECURRING -> R.string.plan_refused_recurring
            MealRefusalReason.NO_CALENDAR -> R.string.plan_refused_no_calendar
        },
        refused.title,
    )
    LaunchedEffect(refused) {
        snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        actions.onEndRefusal(refused)
    }
}

/** A swipe must move this far before it changes the week. */
private const val SWIPE_THRESHOLD_DP = 72

/** Keeps the slot a new meal is added to across configuration changes. */
private val SlotSaver = androidx.compose.runtime.saveable.Saver<Pair<LocalDate, MealSlot>?, String>(
    save = { it?.let { (date, slot) -> "${date.toEpochDay()}:${slot.name}" } ?: "" },
    restore = { text ->
        text.split(':').takeIf { it.size == 2 }?.let { (day, slot) ->
            LocalDate.ofEpochDay(day.toLong()) to MealSlot.valueOf(slot)
        }
    },
)
