package io.github.tycho991.kombu.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.SlotTimes
import io.github.tycho991.kombu.data.meals.SlotTimesResult
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Why the slot times were not saved. */
enum class SlotTimesError { UNREACHABLE, NOT_OWNER, FAILED }

/** What the meal-times screen shows (spec "Changing the slot times"). */
data class SlotTimesUiState(
    val loading: Boolean = true,
    val calendar: PlanCalendar? = null,
    /** The times as the user set them on this screen, starting with the calendar's. */
    val draft: Map<MealSlot, LocalTime> = emptyMap(),
    val saving: Boolean = false,
    val error: SlotTimesError? = null,
    /** Whether the times were saved, so that the screen says so and closes. */
    val saved: Boolean = false,
) {
    /** Whether the account may change the times: only the owner of the plan calendar (design D3 of meal-plan). */
    val editable: Boolean get() = calendar?.owned == true

    /** The draft when it is in order, breakfast before lunch before dinner, or `null`. */
    val ordered: SlotTimes? get() {
        val breakfast = draft[MealSlot.BREAKFAST]
        val lunch = draft[MealSlot.LUNCH]
        val dinner = draft[MealSlot.DINNER]
        val inOrder = breakfast != null && lunch != null && dinner != null && breakfast < lunch && lunch < dinner
        return if (inOrder) SlotTimes(breakfast, lunch, dinner) else null
    }

    /** Whether the draft differs from the calendar's times. */
    val changed: Boolean get() = calendar != null && MealSlot.entries.any { draft[it] != calendar.slots.of(it) }
}

/** Changing the slot times of the plan calendar, owner only and online only (spec "Changing the slot times"). */
class SlotTimesViewModel(
    private val calendars: PlanCalendarRepository,
    /** The text written before the times into the calendar's description. */
    private val label: String,
) : ViewModel() {
    private val screen = MutableStateFlow(Screen())

    /** The state of the screen. */
    val state: StateFlow<SlotTimesUiState> =
        combine(calendars.calendar(), screen) { calendar, current ->
            SlotTimesUiState(
                loading = false,
                calendar = calendar,
                draft = MealSlot.entries.associateWith { slot ->
                    current.draft[slot] ?: calendar?.slots?.of(slot) ?: SlotTimes.DEFAULT.of(slot)
                },
                saving = current.saving,
                error = current.error,
                saved = current.saved,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SlotTimesUiState())

    /** Sets the start of [slot] in the draft. */
    fun set(slot: MealSlot, time: LocalTime) = screen.update {
        it.copy(
            draft = it.draft + (slot to time),
            error = null,
        )
    }

    /** Writes the draft into the calendar's description; nothing changes when that fails. */
    fun save() {
        val times = state.value.ordered ?: return
        screen.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val error = when (val result = calendars.setSlotTimes(times, label)) {
                SlotTimesResult.Saved -> null

                SlotTimesResult.NotOwner -> SlotTimesError.NOT_OWNER

                // The plan calendar was stopped meanwhile: nothing was written.
                SlotTimesResult.NoCalendar -> SlotTimesError.FAILED

                is SlotTimesResult.Failed -> errorOf(result.error)
            }
            screen.update { it.copy(saving = false, error = error, saved = error == null) }
        }
    }

    private fun errorOf(error: NextcloudError): SlotTimesError =
        if (error == NextcloudError.Unreachable) SlotTimesError.UNREACHABLE else SlotTimesError.FAILED

    private data class Screen(
        val draft: Map<MealSlot, LocalTime> = emptyMap(),
        val saving: Boolean = false,
        val error: SlotTimesError? = null,
        val saved: Boolean = false,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
