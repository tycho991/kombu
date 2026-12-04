package io.github.tycho991.kombu.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.SlotTimes
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import java.time.LocalDate
import java.time.ZoneId

/** One side of a meal conflict, by the units the user plans (spec "Conflicts on meals"). */
data class MealVersion(
    val title: String,
    val date: LocalDate?,
    /** The slot, or `null` for an all-day event. */
    val slot: MealSlot?,
    val servings: Int?,
    /** The recipe's name when it is on the device, its Cookbook id otherwise, or `null` without recipe. */
    val recipe: String?,
)

/** What the meal conflict view shows. */
data class MealConflictUiState(
    val loading: Boolean = true,
    val kind: TaskConflict? = null,
    /** This device's version, or `null` when the meal was removed here. */
    val mine: MealVersion? = null,
    /** The server's version, or `null` when the meal was removed there. */
    val server: MealVersion? = null,
    /** Whether the conflict is gone, resolved here or by a sync, so that the view closes. */
    val done: Boolean = false,
) {
    /** The meal's title for the explanation. */
    val title: String get() = mine?.title ?: server?.title.orEmpty()
}

/** The conflict view of one meal: both versions, "Keep mine" and "Take the server's" (design D7 of meal-plan). */
@Suppress("LongParameterList") // The view model gets the meal, its repositories, the sync and the time zone.
class MealConflictViewModel(
    private val localId: Long,
    private val meals: MealRepository,
    private val calendars: PlanCalendarRepository,
    private val recipes: RecipeRepository,
    private val sync: SyncControl,
    private val server: suspend () -> HttpUrl?,
    private val zone: () -> ZoneId,
) : ViewModel() {
    private val mutableState = MutableStateFlow(MealConflictUiState())
    private var seen: LocalMeal? = null

    /** The state of the screen. */
    val state: StateFlow<MealConflictUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    /** Resolves the conflict with [choice]; when a sync changed the meal meanwhile, it is shown again instead. */
    fun resolve(choice: Resolution) {
        val meal = seen ?: return
        viewModelScope.launch {
            if (meals.resolve(meal, choice)) {
                sync.afterLocalChange()
                mutableState.update { it.copy(done = true) }
            } else {
                load()
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val meal = meals.meal(localId)
            val kind = meal?.let(meals::conflictOf)
            seen = meal
            if (meal == null || kind == null) {
                mutableState.update { it.copy(loading = false, done = true) }
                return@launch
            }
            val slots = calendars.calendar().first()?.slots ?: SlotTimes.DEFAULT
            val names = recipes.recipes().first().mapNotNull { recipe ->
                val name = recipe.shown?.let(RecipeFields::read)?.name
                val id = recipe.remoteId
                if (id != null && name != null) id to name else null
            }.toMap()
            val url = server()
            fun version(ics: String?): MealVersion? = ics?.let { versionOf(it, slots, url, names) }
            mutableState.value = MealConflictUiState(
                loading = false,
                kind = kind,
                mine = if (kind == TaskConflict.CHANGED_ON_SERVER_DELETED_HERE) null else version(meal.shown),
                server = if (kind == TaskConflict.DELETED_ON_SERVER) null else version(meal.server),
            )
        }
    }

    /** The meal of [ics] as the view compares it, with the recipe's name from [names] when it is on the device. */
    private fun versionOf(ics: String, slots: SlotTimes, server: HttpUrl?, names: Map<String, String>): MealVersion? {
        val event = VEvent.parse(ics) ?: return null
        val times = event.times(zone())
        val start = times?.start?.atZone(zone())
        val recipe = event.recipe(server)
        return MealVersion(
            title = event.summary.orEmpty(),
            date = start?.toLocalDate(),
            slot = if (times == null || times.allDay) null else start?.let { slots.slotOf(it.toLocalTime()) },
            servings = event.servings,
            recipe = recipe?.let { names[it] ?: it },
        )
    }
}
