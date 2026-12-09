package io.github.tycho991.kombu.ui.plan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.data.meals.MealEdit
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealResult
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.MealSyncStatus
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.PlannedMeal
import io.github.tycho991.kombu.data.meals.PlannedRecipe
import io.github.tycho991.kombu.data.meals.SyncedPeriod
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.ui.recipeWeights
import io.github.tycho991.kombu.ui.recipes.list.RecipeSuggestion
import io.github.tycho991.kombu.ui.recipes.list.recipeSuggestions
import io.github.tycho991.kombu.ui.sync.SyncLight
import io.github.tycho991.kombu.ui.sync.syncLight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** One day of the shown week: its all-day events, then its slots with their meals (spec "Week view"). */
data class PlanDay(
    val date: LocalDate,
    val today: Boolean,
    val allDay: List<PlannedMeal> = emptyList(),
    /** The meals of each slot, earliest first. */
    val slots: Map<MealSlot, List<PlannedMeal>> = MealSlot.entries.associateWith { emptyList() },
)

/** A local recipe the meal sheet can plan. */
data class RecipeChoice(val localId: Long, val remoteId: String?, val name: String, val servings: Int?)

/** Why an edit of a meal was not stored (spec "Refused meal edits are pointed out"). */
enum class MealRefusalReason { CONFLICT, READ_ONLY, GONE, NOT_FOUND, RECURRING, NO_CALENDAR }

/** A refused edit of the meal [title], shown once as a notice. */
data class MealRefusal(val title: String, val reason: MealRefusalReason)

/** The details of an open meal: the meal as it was opened, and its recipe's local id if it is on the device. */
data class MealDetails(val meal: PlannedMeal, val recipeLocalId: Long?)

/** The state of the week view. */
data class PlanUiState(
    val loading: Boolean = true,
    val calendar: PlanCalendar? = null,
    val today: LocalDate,
    val firstDay: LocalDate,
    /** The day of the shown week to bring into view: today, the day asked for, or else the week's first day. */
    val focusDay: LocalDate = firstDay,
    val days: List<PlanDay> = emptyList(),
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val running: Boolean = false,
    /** The status light of the meal sync (spec "Sync status of the plan"). */
    val light: SyncLight = SyncLight(),
    val lastSuccessAt: Long? = null,
    val conflicts: Int = 0,
    /** The local recipes for the meal sheet's search, sorted by name. */
    val recipes: List<RecipeChoice> = emptyList(),
    /** The recipes the bottom field suggests for its text (spec "Recipe field at the bottom of the plan"). */
    val suggestions: List<RecipeChoice> = emptyList(),
    /** The meal being removed while its undo is offered; it is hidden meanwhile. */
    val removing: PlannedMeal? = null,
    val refused: MealRefusal? = null,
    val details: MealDetails? = null,
    /** The planned meals of the chosen days, until the shopping sheet is opened with them. */
    val shopping: MealsToShop? = null,
    /** Whether the chosen days have no planned recipe, until that notice was shown (spec "No planned recipe"). */
    val noPlannedRecipe: Boolean = false,
) {
    /** Whether meals can be added, changed and removed (spec "Read-only and gone plan calendars"). */
    val editable: Boolean get() = calendar != null && calendar.writable && calendar.state == PlanState.ACTIVE

    /** Whether the shown week is the current one. */
    val isCurrentWeek: Boolean get() = !today.isBefore(firstDay) && today.isBefore(firstDay.plusWeeks(1))
}

/** What the user asks for in the meal sheet; the [slot] is `null` for an all-day event the user did not move. */
data class MealDraft(
    val title: String,
    val recipe: RecipeChoice?,
    val servings: Int?,
    val date: LocalDate,
    val slot: MealSlot?,
)

/**
 * The week view of the plan (spec meal-plan, design D9): one week at a time from the locale's first day of the week,
 * within the synced period, with every edit stored at once and synced shortly after.
 */
// Each public function is one action of the week view, and they all change the one screen state; splitting the view
// model would split that state. It gets its repositories, the sync and the locale's time as they are.
@Suppress("LongParameterList", "TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModel(
    private val meals: MealRepository,
    calendars: PlanCalendarRepository,
    private val recipes: RecipeRepository,
    private val sync: SyncControl,
    status: Flow<MealSyncStatus>,
    private val saved: SavedStateHandle,
    private val locale: Locale,
    private val clock: () -> Long,
    private val zone: () -> ZoneId,
    /** A day whose week to show first, such as the day a recipe was just planned for; today when `null`. */
    initialDay: LocalDate? = null,
    /** Outlives the view model, to store a removal whose undo offer the screen's end cut short. */
    private val background: CoroutineScope,
    /** The starts of the planned meals per local recipe, in epoch milliseconds, for the bottom field's suggestions. */
    plannedTimes: Flow<Map<Long, List<Long>>> = flowOf(emptyMap()),
) : ViewModel() {
    private val today: LocalDate get() = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()
    private val focus = MutableStateFlow(initialDay?.takeIf { SyncedPeriod.contains(today, it) } ?: today)
    private val week = MutableStateFlow(saved.get<Long>(WEEK)?.let(LocalDate::ofEpochDay) ?: weekOf(focus.value))
    private val screen = MutableStateFlow(Screen())
    private val collator = Collator.getInstance(locale)

    private val choices = recipes.recipes().map { rows ->
        rows.mapNotNull { recipe ->
            val values = recipe.shown?.let(RecipeFields::read)
            values?.name?.let { RecipeChoice(recipe.localId, recipe.remoteId, it, values.servings) }
        }.sortedWith(compareBy(collator) { it.name })
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1) // Read once for both.

    /**
     * The recipes the bottom field suggests: the likely ones while it is empty, else the matching ones, ranked by the
     * planned meals and the cooking history (design D5 of unified-input-bar).
     */
    private val suggestions: Flow<List<RecipeChoice>> =
        combine(
            choices,
            saved.getStateFlow(QUERY, ""),
            combine(plannedTimes, recipes.cookingStarts(), ::Pair),
        ) { all, query, (planned, cooked) ->
            val byId = all.associateBy { it.localId }
            val weights = recipeWeights(planned, cooked, clock())
            recipeSuggestions(query, all.map { RecipeSuggestion(it.localId, it.name) }, weights, locale)
                .mapNotNull { byId[it.localId] }
        }

    /** The state of the screen. */
    val state: StateFlow<PlanUiState> =
        combine(
            calendars.calendar(),
            combine(week, focus, ::Pair).flatMapLatest { (first, day) ->
                meals.week(first).map { Triple(first, day, it) }
            },
            combine(status, sync.running, ::Pair),
            combine(choices, suggestions, ::Pair),
            screen,
        ) { calendar, (first, day, planned), (synced, running), (recipes, suggested), current ->
            val now = today
            val visible = planned.filter { it.localId != current.removing?.localId }
            PlanUiState(
                loading = false,
                calendar = calendar,
                today = now,
                firstDay = first,
                focusDay = day.takeIf { it.inWeekOf(first) } ?: first,
                days = List(DAYS) { first.plusDays(it.toLong()) }.map { date -> day(date, now, visible) },
                canGoBack = SyncedPeriod.contains(now, first.minusDays(1)),
                canGoForward = SyncedPeriod.contains(now, first.plusWeeks(1)),
                running = running,
                light = syncLight(
                    running = running,
                    problem = synced.problem,
                    pending = synced.pending,
                    attention = synced.conflicts + synced.refused,
                ),
                lastSuccessAt = synced.lastSuccessAt,
                conflicts = synced.conflicts,
                recipes = recipes,
                suggestions = suggested,
                removing = current.removing,
                refused = current.refused,
                details = current.details,
                shopping = current.shopping,
                noPlannedRecipe = current.noPlannedRecipe,
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            PlanUiState(today = today, firstDay = week.value),
        )

    /**
     * The text of the bottom field. It is Compose state that changes as soon as the user types, so that the field
     * loses no keystrokes while the suggestions follow.
     */
    val query: String get() = queryText

    private var queryText by mutableStateOf(saved[QUERY] ?: "")

    /** Sets the text of the bottom field. */
    fun setQuery(text: String) {
        queryText = text
        saved[QUERY] = text
    }

    /** Shows the week before the shown one. */
    fun previousWeek() = show(week.value.minusWeeks(1))

    /** Shows the week after the shown one. */
    fun nextWeek() = show(week.value.plusWeeks(1))

    /** Shows the current week. */
    fun currentWeek() = show(weekOf(today))

    /** Shows the week that contains [date], if it lies in the synced period. */
    fun showWeekOf(date: LocalDate) = show(weekOf(date), date)

    /** Shows the week from [first] with [day] in view, or today if the week has it, or else its first day. */
    private fun show(first: LocalDate, day: LocalDate? = null) {
        val now = today
        val inPeriod = SyncedPeriod.contains(now, first) || SyncedPeriod.contains(now, first.plusDays(DAYS - 1L))
        if (inPeriod) {
            focus.value = listOfNotNull(day, now).firstOrNull { it.inWeekOf(first) } ?: first
            week.value = first
            saved[WEEK] = first.toEpochDay()
        }
    }

    /** Syncs at once (spec "Sync status of the plan"). */
    fun syncNow() = sync.syncNow()

    /** Plans [draft] as a new meal; the sheet closes at once and refusals are pointed out. */
    fun add(draft: MealDraft) {
        viewModelScope.launch {
            val recipe = draft.recipe?.let { PlannedRecipe(it.localId, it.remoteId) }
            val title = draft.recipe?.name ?: draft.title.trim()
            stored(title, meals.add(draft.date, draft.slot ?: MealSlot.DINNER, title, recipe, draft.servings))
        }
    }

    /** Opens the details of [meal], with its recipe if that is on the device. */
    fun open(meal: PlannedMeal) {
        viewModelScope.launch {
            val recipe = meals.recipeOf(meal)
            screen.update { it.copy(details = MealDetails(meal, recipe)) }
        }
    }

    /** Closes the meal details. */
    fun closeDetails() = screen.update { it.copy(details = null) }

    /** Stores the changes of [draft] to [meal] in one step (spec "Several meal properties change in one step"). */
    fun save(meal: PlannedMeal, draft: MealDraft) {
        screen.update { it.copy(details = null) }
        val edits = buildList {
            val title = draft.title.trim()
            // Only a meal without recipe has a title of its own; a recipe meal is named after its recipe.
            val ownTitle = meal.recipeId == null && meal.pendingRecipeLocalId == null
            if (ownTitle && title.isNotEmpty() && title != meal.title) add(MealEdit.Rename(title))
            if (draft.servings != meal.servings) add(MealEdit.SetServings(draft.servings))
            val slot = draft.slot
            if (slot != null && (draft.date != meal.date || slot != meal.slot)) add(MealEdit.Move(draft.date, slot))
        }
        if (edits.isNotEmpty()) {
            viewModelScope.launch { stored(meal.title, meals.change(meal.localId, *edits.toTypedArray())) }
        }
    }

    /** Hides [meal] and offers to undo its removal; it is stored only when the offer ends (spec "Removing a meal"). */
    fun remove(meal: PlannedMeal) {
        val earlier = screen.value.removing
        screen.update { it.copy(details = null, removing = meal) }
        // A removal still waiting is stored now, so that a second one does not drop it.
        if (earlier != null) viewModelScope.launch { stored(earlier.title, meals.remove(earlier.localId)) }
    }

    /** Leaving the plan, for example for another area, ends the offer to undo a removal: the removal is stored. */
    override fun onCleared() {
        val meal = screen.value.removing ?: return
        background.launch { meals.remove(meal.localId) }
    }

    /** Ends the offer to undo a removal: [undo] brings the meal back, otherwise the removal is stored. */
    fun endRemoval(undo: Boolean) {
        val meal = screen.value.removing ?: return
        screen.update { it.copy(removing = null) }
        if (!undo) viewModelScope.launch { stored(meal.title, meals.remove(meal.localId)) }
    }

    /**
     * Collects the planned meals from [first] up to and including [last] for the shopping sheet, or points out that
     * they hold no planned recipe (spec recipe-shopping, "Adding planned meals").
     */
    fun shop(first: LocalDate, last: LocalDate) {
        viewModelScope.launch {
            val found = mealsToShop(meals, recipes, first, last)
            screen.update {
                if (found.parts.isEmpty()) it.copy(noPlannedRecipe = true) else it.copy(shopping = found)
            }
        }
    }

    /** Tells that the shopping sheet was opened with the collected meals, or the notice without recipe was shown. */
    fun shoppingHandled() = screen.update { it.copy(shopping = null, noPlannedRecipe = false) }

    /** Ends pointing out [refusal], once its notice was shown. */
    fun endRefusal(refusal: MealRefusal) = screen.update { if (it.refused == refusal) it.copy(refused = null) else it }

    private fun stored(title: String, result: MealResult) {
        val reason = when (result) {
            is MealResult.Done -> null
            MealResult.InConflict -> MealRefusalReason.CONFLICT
            MealResult.ReadOnly -> MealRefusalReason.READ_ONLY
            MealResult.CalendarGone -> MealRefusalReason.GONE
            MealResult.NotFound -> MealRefusalReason.NOT_FOUND
            MealResult.Recurring -> MealRefusalReason.RECURRING
            MealResult.NoCalendar -> MealRefusalReason.NO_CALENDAR
        }
        if (reason == null) sync.afterLocalChange() else screen.update { it.copy(refused = MealRefusal(title, reason)) }
    }

    private fun LocalDate.inWeekOf(first: LocalDate): Boolean =
        !isBefore(first) && isBefore(first.plusDays(DAYS.toLong()))

    private fun weekOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek(locale)))

    private fun day(date: LocalDate, now: LocalDate, planned: List<PlannedMeal>): PlanDay {
        val (allDay, timed) = planned.filter { it.date == date }.partition { it.allDay }
        return PlanDay(
            date = date,
            today = date == now,
            allDay = allDay.sortedBy { it.title },
            slots = MealSlot.entries.associateWith { slot -> timed.filter { it.slot == slot }.sortedBy { it.start } },
        )
    }

    private data class Screen(
        val removing: PlannedMeal? = null,
        val refused: MealRefusal? = null,
        val details: MealDetails? = null,
        val shopping: MealsToShop? = null,
        val noPlannedRecipe: Boolean = false,
    )

    private companion object {
        const val WEEK = "week"
        const val QUERY = "query"
        const val DAYS = 7
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * The first day of the week in [locale]. ICU infers the region of a locale without one, such as Germany for German,
 * where `java.time.temporal.WeekFields` would fall back to Sunday.
 */
internal fun firstDayOfWeek(locale: Locale): DayOfWeek {
    val icu = android.icu.util.Calendar.getInstance(android.icu.util.ULocale.forLocale(locale)).firstDayOfWeek
    // ICU counts from Sunday = 1, java.time from Monday = 1.
    return DayOfWeek.SUNDAY.plus(icu - 1L)
}
