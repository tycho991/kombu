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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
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
import io.github.tycho991.kombu.ui.AreaMenu
import io.github.tycho991.kombu.ui.AreaMenuEntry
import io.github.tycho991.kombu.ui.AreaSnackbarHost
import io.github.tycho991.kombu.ui.SharedName
import io.github.tycho991.kombu.ui.recipes.plan.PlanRecipeHost
import io.github.tycho991.kombu.ui.recipes.plan.PlanRecipeViewModel
import io.github.tycho991.kombu.ui.recipes.plan.RecipeToPlan
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingHost
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingViewModel
import io.github.tycho991.kombu.ui.rememberComingNotice
import io.github.tycho991.kombu.ui.shopping.Notice
import io.github.tycho991.kombu.ui.sync.SyncPullBox
import io.github.tycho991.kombu.ui.sync.SyncStatusLight
import io.github.tycho991.kombu.ui.sync.SyncStatusSheet
import java.time.LocalDate

/**
 * The week view with its view model (spec meal-plan, "Week view"), and with [planning] the planning of a recipe the
 * bottom field suggests (design D4 of unified-input-bar).
 */
@Composable
fun PlanRoute(
    viewModel: PlanViewModel,
    onChooseCalendar: () -> Unit,
    onMealTimes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenConflict: (Long) -> Unit,
    onOpenRecipe: (Long, Int?) -> Unit,
    onSignInAgain: () -> Unit,
    shopping: RecipeShoppingViewModel? = null,
    onOpenList: () -> Unit = {},
    planning: PlanRecipeViewModel? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    val found = state.shopping
    LaunchedEffect(found) {
        if (found != null) {
            shopping?.openMeals(found.parts, found.withoutRecipe, found.recipeMissing)
            viewModel.shoppingHandled()
        }
    }
    PlanScreen(
        state = state,
        snackbars = snackbars,
        query = viewModel.query,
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
            onOpenSettings = onOpenSettings,
            onOpenConflict = onOpenConflict,
            onOpenRecipe = onOpenRecipe,
            onSignInAgain = onSignInAgain,
            onShop = if (shopping == null) null else viewModel::shop,
            onEndNoPlannedRecipe = viewModel::shoppingHandled,
            onQuery = viewModel::setQuery,
            onPlanRecipe = planning?.let { host -> { host.start(RecipeToPlan(it.localId, it.name, it.servings)) } },
        ),
    )
    if (shopping != null) RecipeShoppingHost(shopping, snackbars, onOpenList)
    // "Show" after planning from the bottom field brings the planned day's week (spec "Planning a suggestion").
    if (planning != null) {
        // The field empties once the recipe is planned, not when the dialog is cancelled (spec "Planning a
        // suggestion").
        val planned = planning.state.collectAsStateWithLifecycle().value.planned
        LaunchedEffect(planned) { if (planned != null) viewModel.setQuery("") }
        PlanRecipeHost(planning, snackbars, viewModel::showWeekOf, onChooseCalendar)
    }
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
    val onOpenSettings: () -> Unit = {},
    val onOpenConflict: (Long) -> Unit = {},
    /** Opens the recipe with this local id, at the meal's servings if it has some. */
    val onOpenRecipe: (Long, Int?) -> Unit = { _, _ -> },
    val onSignInAgain: () -> Unit = {},
    /** Puts the planned meals of the chosen days on a shopping list; `null` when the plan does not offer it. */
    val onShop: ((LocalDate, LocalDate) -> Unit)? = null,
    val onEndNoPlannedRecipe: () -> Unit = {},
    /** Sets the text of the bottom field. */
    val onQuery: (String) -> Unit = {},
    /** Asks for the day and slot of a recipe the bottom field suggested; without it, the plan shows no field. */
    val onPlanRecipe: ((RecipeChoice) -> Unit)? = null,
)

/** What the meal sheet is open for. */
sealed interface SheetTarget {
    /** A new meal in [slot] on [date]. */
    data class Add(val date: LocalDate, val slot: MealSlot) : SheetTarget

    /** The meal of [details]. */
    data class Edit(val details: MealDetails) : SheetTarget
}

/**
 * The week view: title bar, week navigation, notices and the seven day cards (design D9 of meal-plan), and on a plan
 * the user may change the bottom field with the [query] for planning a recipe (design D4 of unified-input-bar).
 */
@Composable
fun PlanScreen(
    state: PlanUiState,
    actions: PlanActions,
    modifier: Modifier = Modifier,
    snackbars: SnackbarHostState = remember { SnackbarHostState() },
    query: String = "",
) {
    var choosingDays by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable(stateSaver = SlotSaver) { mutableStateOf<Pair<LocalDate, MealSlot>?>(null) }
    RemovalSnackbar(state, actions, snackbars)
    RefusalSnackbar(state, actions, snackbars)
    NoPlannedRecipeSnackbar(state, actions, snackbars)
    val onComing = rememberComingNotice(snackbars)
    Scaffold(
        modifier = modifier,
        topBar = { PlanTopBar(state, actions, onShop = { choosingDays = true }) },
        bottomBar = { PlanBottomBar(state, query, actions, onComing) },
        snackbarHost = { AreaSnackbarHost(snackbars) },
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
    val onShop = actions.onShop
    if (choosingDays && onShop != null) {
        val shownEnd = state.days.lastOrNull()?.date ?: state.today
        ShoppingDaysDialog(
            today = state.today,
            initialEnd = if (shownEnd.isBefore(state.today)) state.today else shownEnd,
            onChoose = { first, last ->
                choosingDays = false
                onShop(first, last)
            },
            onDismiss = { choosingDays = false },
        )
    }
    state.details?.let { DetailsSheet(it, state, actions) }
}

/** The meal sheet for the open meal's details. */
@Composable
private fun DetailsSheet(details: MealDetails, state: PlanUiState, actions: PlanActions) {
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

/** The title with the week, the status light and the menu (design D9 of meal-plan). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanTopBar(state: PlanUiState, actions: PlanActions, onShop: () -> Unit) {
    var status by rememberSaveable { mutableStateOf(false) }
    TopAppBar(
        title = {
            val days = state.days
            val calendar = state.calendar
            if (calendar != null && days.isNotEmpty()) {
                // The week instead of the calendar's name, with the share symbol of the plan calendar (spec sharing).
                SharedName(
                    stringResource(R.string.plan_week_range, shortDate(days.first().date), shortDate(days.last().date)),
                    calendar.owned,
                    calendar.ownerName,
                    calendar.sharedByMe,
                )
            } else {
                Text(stringResource(R.string.plan_title))
            }
        },
        actions = {
            if (state.calendar != null) SyncStatusLight(state.light, onClick = { status = true })
            PlanMenu(state, actions, onShop)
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

/**
 * The area menu: choosing the plan calendar, with one the meal times and shopping for the planned meals, and the
 * settings (spec app-settings, "Settings from every area").
 */
@Composable
private fun PlanMenu(state: PlanUiState, actions: PlanActions, onShop: () -> Unit) {
    val entries = buildList {
        add(AreaMenuEntry(stringResource(R.string.plan_menu_calendar), actions.onChooseCalendar))
        if (state.calendar != null) add(AreaMenuEntry(stringResource(R.string.plan_menu_times), actions.onMealTimes))
        if (state.calendar != null && actions.onShop != null) {
            add(AreaMenuEntry(stringResource(R.string.recipe_shopping_action), onShop))
        }
    }
    AreaMenu(entries, actions.onOpenSettings)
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
    val list = rememberLazyListState()
    // On a phone a week is taller than the screen: bring today, or the day asked for, into view.
    LaunchedEffect(state.firstDay, state.focusDay, state.days.isNotEmpty()) {
        val index = state.days.indexOfFirst { it.date == state.focusDay }
        if (index >= 0) list.scrollToItem(index)
    }
    LazyColumn(
        state = list,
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
