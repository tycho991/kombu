package io.github.tycho991.kombu.ui.cooking

import android.database.SQLException
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.cookbookclient.ImageSize
import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.cookbookclient.RecipeValues
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.durationparser.StepDuration
import io.github.tycho991.kombu.durationparser.StepDurations
import io.github.tycho991.kombu.ingredientparser.ScaledText
import io.github.tycho991.kombu.timers.CookingTimer
import io.github.tycho991.kombu.timers.CookingTimers
import io.github.tycho991.kombu.ui.recipes.detail.IngredientRow
import io.github.tycho991.kombu.ui.recipes.scaledIngredients
import io.github.tycho991.kombu.ui.recipes.scaledSteps
import io.github.tycho991.kombu.ui.recipes.scalingFactor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.time.Duration

/** The state of cooking mode. */
sealed interface CookingUiState {
    /** The recipe is being read. */
    data object Loading : CookingUiState

    /** The recipe no longer exists or was deleted here; cooking mode closes. */
    data object Gone : CookingUiState

    /**
     * The recipe at the chosen [servings]: its [ingredients] and the quantities in its [steps] scaled to them,
     * the [ticked] ingredient indices, and the step page the user left for the overview ([lastStep], from 1).
     * The raw [values] give the step texts as stored, for finding their timers.
     */
    data class Shown(
        val values: RecipeValues,
        val image: File?,
        val imageVersion: Long,
        val servings: Int?,
        val ingredients: List<IngredientRow>,
        val steps: List<ScaledText>,
        val ticked: Set<Int>,
        val lastStep: Int?,
        /** The durations found in each step's text, for its timer buttons (spec "Timers from step text"). */
        val durations: List<List<StepDuration>> = steps.map { emptyList() },
    ) : CookingUiState {
        /** The recipe's name, empty when it has none. */
        val name: String get() = values.name.orEmpty()
    }
}

/**
 * Cooking mode for the recipe with [localId] (spec cooking-mode, design D4). Servings, the open page, the last step
 * and the ticked ingredients live in [saved]: they survive rotation and process death, and a new cooking session,
 * which gets a new handle, starts without ticks. Ingredients are ticked by index, so a tick stays on its line when
 * the servings change.
 *
 * Opening the cooking mode records a start in the cooking history, once per session, kept in [saved] (design D5 of
 * thumb-reach-layout); returning to it from a timer notification is no new start. A failure to record is logged and
 * does not keep the cooking mode from opening (design D9).
 *
 * @param startServings the servings the recipe view showed, or `null` for the recipe's own.
 * @param startStep the step (from 1) to open, from a timer notification; `null` opens the overview.
 * @param clock the current time in epoch milliseconds.
 */
class CookingViewModel(
    private val localId: Long,
    startServings: Int?,
    startStep: Int?,
    private val recipes: RecipeRepository,
    private val timers: CookingTimers,
    private val saved: SavedStateHandle,
    private val locale: Locale,
    computation: CoroutineDispatcher = Dispatchers.IO,
    clock: () -> Long = System::currentTimeMillis,
    /** Records an error where Kombu gives up an action in the error log (spec error-log). */
    recordError: (Throwable) -> Unit = {},
) : ViewModel() {
    init {
        if (!saved.contains(PAGE)) saved[PAGE] = startStep ?: OVERVIEW
        if (!saved.contains(SERVINGS) && startServings != null) saved[SERVINGS] = startServings
        if (!saved.contains(RECORDED) && startStep == null) {
            saved[RECORDED] = true
            val at = clock()
            viewModelScope.launch {
                try {
                    recipes.recordCooking(localId, at)
                } catch (e: SQLException) {
                    Log.w(LOG_TAG, "Could not record the cooking start", e)
                    recordError(e)
                }
            }
        }
    }

    /** The page to show first: 0 is the overview, step pages count from 1. */
    val initialPage: Int get() = saved[PAGE] ?: OVERVIEW

    private val loaded = recipes.recipe(localId)
        .map { row -> row?.takeIf { it.state != RecipeState.DELETED }?.shown?.let { it to row.localId } }
        .flowOn(computation)

    /** The state of the screen. */
    val state: StateFlow<CookingUiState> =
        combine(
            loaded,
            saved.getStateFlow<Int?>(SERVINGS, null),
            saved.getStateFlow(TICKED, arrayListOf<Int>()),
            saved.getStateFlow<Int?>(LAST_STEP, null),
        ) { recipe, chosen, ticked, lastStep ->
            if (recipe == null) {
                CookingUiState.Gone
            } else {
                val values = RecipeFields.read(recipe.first)
                val stored = values.servings
                val servings = if (stored == null) null else chosen ?: stored
                val factor = scalingFactor(stored, servings)
                val image = recipes.imageFile(recipe.second, ImageSize.FULL)
                CookingUiState.Shown(
                    values = values,
                    image = image,
                    imageVersion = image?.lastModified() ?: 0,
                    servings = servings,
                    ingredients = scaledIngredients(values.ingredients, factor, locale),
                    steps = scaledSteps(values.steps, factor, locale),
                    ticked = ticked.toSet(),
                    lastStep = lastStep,
                    durations = values.steps.map(StepDurations::find),
                )
            }
        }.flowOn(computation)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CookingUiState.Loading)

    /** All running, paused and ringing timers, of this and other recipes (spec "Running timers"). */
    val running: StateFlow<List<CookingTimer>> =
        timers.timers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    /** Whether timers can ring outside the app (spec "Notification permission for timers"). */
    val canNotify: Boolean get() = timers.canNotify

    /** Whether timers ring on time; without exact alarms they may ring late (design D5). */
    val exactAlarms: Boolean get() = timers.exactAlarms

    /** The current time of the timers' clock, for remaining times. */
    fun now(): Long = timers.clock()

    /** Starts a timer for [duration] of the step [step] (from 1); a range runs for its lower bound. */
    fun startTimer(step: Int, duration: StepDuration) {
        val name = (state.value as? CookingUiState.Shown)?.name.orEmpty()
        viewModelScope.launch {
            timers.start(localId, name, step, duration.text, duration.min, duration.max?.minus(duration.min))
        }
    }

    /** Pauses the timer [id]. */
    fun pauseTimer(id: String) = timerAction { timers.pause(id) }

    /** Lets the paused timer [id] run on. */
    fun resumeTimer(id: String) = timerAction { timers.resume(id) }

    /** Adds [by] to the timer [id]. */
    fun extendTimer(id: String, by: Duration) = timerAction { timers.extend(id, by) }

    /** Stops and removes the timer [id], also a ringing one. */
    fun cancelTimer(id: String) = timerAction { timers.cancel(id) }

    private fun timerAction(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    /** Shows the recipe for [servings], at least one. */
    fun setServings(servings: Int) {
        saved[SERVINGS] = servings.coerceAtLeast(1)
    }

    /** Ticks the ingredient line at [index] off, or unticks it. */
    fun toggle(index: Int) {
        val ticked = saved.get<ArrayList<Int>>(TICKED).orEmpty()
        saved[TICKED] = ArrayList(if (index in ticked) ticked - index else ticked + index)
    }

    /** Remembers the [page] the user is on, so that it survives process death. */
    fun setPage(page: Int) {
        saved[PAGE] = page
    }

    /** The user went from the step page [step] back to the overview; the overview offers to continue there. */
    fun returnToOverview(step: Int) {
        saved[LAST_STEP] = step
        saved[PAGE] = OVERVIEW
    }

    private companion object {
        const val OVERVIEW = 0
        const val PAGE = "page"
        const val SERVINGS = "servings"
        const val TICKED = "ticked"
        const val LAST_STEP = "lastStep"
        const val RECORDED = "recorded"
        const val LOG_TAG = "Kombu"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
