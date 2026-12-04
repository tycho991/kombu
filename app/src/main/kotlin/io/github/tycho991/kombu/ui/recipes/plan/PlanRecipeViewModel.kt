package io.github.tycho991.kombu.ui.recipes.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealResult
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.PlannedRecipe
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The recipe the recipe view offers to plan, with the servings it shows. */
data class RecipeToPlan(val localId: Long, val name: String, val servings: Int?)

/** Why the recipe cannot be planned: there is no writable plan calendar. */
enum class NoPlanReason { NO_CALENDAR, READ_ONLY, GONE }

/** What planning from the recipe view shows (spec meal-plan, "Planning from the recipe view"). */
data class PlanRecipeUiState(
    /** The recipe whose day and slot the dialog asks for, or `null` while it is closed. */
    val asking: RecipeToPlan? = null,
    /** Today, the preset day, and the base of the synced period the dialog offers. */
    val today: LocalDate = LocalDate.MIN,
    /** The meal just planned, for the message that offers to show the plan. */
    val planned: PlannedHere? = null,
    /** Why the recipe could not be planned, for the message that offers to choose a plan calendar. */
    val refused: NoPlanReason? = null,
)

/** A recipe planned as [title] in [slot] on [date]. */
data class PlannedHere(val title: String, val date: LocalDate, val slot: MealSlot)

/**
 * Plans a recipe from the recipe view: it asks for a day within the synced period and a slot, plans the recipe with
 * the servings the view shows, and says where it went (design D9 of meal-plan).
 */
@Suppress("LongParameterList") // The view model gets its repositories, the sync and the device's time as they are.
class PlanRecipeViewModel(
    private val meals: MealRepository,
    private val calendars: PlanCalendarRepository,
    private val recipes: RecipeRepository,
    private val sync: SyncControl,
    private val clock: () -> Long,
    private val zone: () -> ZoneId,
) : ViewModel() {
    private val mutableState = MutableStateFlow(PlanRecipeUiState())

    /** The state of the dialog and the messages. */
    val state: StateFlow<PlanRecipeUiState> = mutableState.asStateFlow()

    private val today: LocalDate get() = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()

    /** Asks for the day and slot of [recipe], or says why it cannot be planned. */
    fun start(recipe: RecipeToPlan) {
        viewModelScope.launch {
            val calendar = calendars.calendar().first()
            val reason = when {
                calendar == null -> NoPlanReason.NO_CALENDAR
                calendar.state == PlanState.GONE -> NoPlanReason.GONE
                !calendar.writable -> NoPlanReason.READ_ONLY
                else -> null
            }
            mutableState.update {
                if (reason == null) it.copy(asking = recipe, today = today) else it.copy(refused = reason)
            }
        }
    }

    /** Closes the dialog without planning. */
    fun dismiss() = mutableState.update { it.copy(asking = null) }

    /** Plans the recipe of the open dialog in [slot] on [date]. */
    fun plan(date: LocalDate, slot: MealSlot) {
        val recipe = mutableState.value.asking ?: return
        mutableState.update { it.copy(asking = null) }
        viewModelScope.launch {
            val remoteId = recipes.recipe(recipe.localId).first()?.remoteId
            val result = meals.add(date, slot, recipe.name, PlannedRecipe(recipe.localId, remoteId), recipe.servings)
            val refused = when (result) {
                is MealResult.Done -> null
                MealResult.ReadOnly -> NoPlanReason.READ_ONLY
                MealResult.CalendarGone -> NoPlanReason.GONE
                else -> NoPlanReason.NO_CALENDAR
            }
            if (refused == null) {
                sync.afterLocalChange()
                mutableState.update { it.copy(planned = PlannedHere(recipe.name, date, slot)) }
            } else {
                mutableState.update { it.copy(refused = refused) }
            }
        }
    }

    /** Ends the message about the planned meal or the refusal, once it was shown. */
    fun messageShown() = mutableState.update { it.copy(planned = null, refused = null) }
}
