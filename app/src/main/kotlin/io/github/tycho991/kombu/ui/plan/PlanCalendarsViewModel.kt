package io.github.tycho991.kombu.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.data.meals.AvailableCalendar
import io.github.tycho991.kombu.data.meals.ChooseResult
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.tasks.StopResult
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A change of the plan calendar that waits for the user's confirmation (spec "Pending changes"). */
sealed interface PendingChoice {
    /** The number of meals whose pending changes or conflicts would be lost. */
    val count: Int

    /** Choosing [calendar] instead of the current one; [created] when the user has just created it. */
    data class Choose(val calendar: EventCalendar, override val count: Int, val created: Boolean = false) :
        PendingChoice

    /** Creating a calendar named [name] and using it. */
    data class Create(val name: String, override val count: Int) : PendingChoice

    /** Stopping the use of the plan calendar. */
    data class Stop(override val count: Int) : PendingChoice
}

/** What the plan calendar choice shows (design D8 of meal-plan). */
data class PlanCalendarsUiState(
    val loading: Boolean = true,
    /** Why the account's calendars could not be loaded, or `null`. */
    val loadError: NextcloudError? = null,
    val calendars: List<AvailableCalendar> = emptyList(),
    /** The plan calendar on this device, also when the server no longer lists it. */
    val current: PlanCalendar? = null,
    val pending: PendingChoice? = null,
    val createFailed: Boolean = false,
    /** Whether a choice was made, so that the screen goes back to the plan. */
    val done: Boolean = false,
    /** A calendar just created and chosen, which the user is offered to share now (spec sharing). */
    val created: PlanCalendar? = null,
)

/** Choosing, creating and stopping the plan calendar (spec meal-plan, "Choosing the plan calendar"). */
class PlanCalendarsViewModel(
    private val calendars: PlanCalendarRepository,
    private val sync: SyncControl,
    /** The text written before the default slot times into a new calendar's description. */
    private val slotTimesLabel: String,
    /** The color of a new calendar as `#RRGGBB`. */
    private val color: String,
) : ViewModel() {
    private val screen = MutableStateFlow(PlanCalendarsUiState())
    private var refreshWhenShown = false

    /** The state of the screen. */
    val state: StateFlow<PlanCalendarsUiState> =
        combine(screen, calendars.calendar()) { current, chosen -> current.copy(current = chosen) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PlanCalendarsUiState())

    init {
        refresh()
    }

    /** Loads the account's calendars from the server. */
    fun refresh() = load(quietly = false)

    /**
     * Loads the calendars; [quietly] keeps the calendars shown during the load and also when it fails, as after coming
     * back from sharing (design D4 of tag-scan-keeps-screens).
     */
    private fun load(quietly: Boolean) {
        if (!quietly) screen.update { it.copy(loading = true) }
        viewModelScope.launch {
            when (val result = calendars.availableCalendars()) {
                // A quiet load leaves a load the user started alone while it runs.
                is NextcloudResult.Success -> screen.update {
                    val running = quietly && it.loading
                    it.copy(
                        loading = running,
                        loadError = if (running) it.loadError else null,
                        calendars = result.value,
                    )
                }

                is NextcloudResult.Failure ->
                    if (!quietly) screen.update { it.copy(loading = false, loadError = result.error) }
            }
        }
    }

    /**
     * Uses [calendar] as the plan, asking first when the current one has pending changes; a calendar the user has
     * just [created] is then offered for sharing.
     */
    fun choose(calendar: EventCalendar, confirmed: Boolean = false, created: Boolean = false) {
        viewModelScope.launch {
            when (val result = calendars.choose(calendar, confirmed)) {
                is ChooseResult.Chosen -> chosen(result.calendar.takeIf { created })

                is ChooseResult.NeedsConfirmation ->
                    screen.update { it.copy(pending = PendingChoice.Choose(calendar, result.count, created)) }
            }
        }
    }

    /** Creates a calendar named [name] and uses it, asking first when the current one has pending changes. */
    fun create(name: String, confirmed: Boolean = false) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            when (val result = calendars.create(trimmed, color, slotTimesLabel, confirmed)) {
                is NextcloudResult.Failure -> screen.update { it.copy(createFailed = true) }

                is NextcloudResult.Success -> when (val choice = result.value) {
                    is ChooseResult.Chosen -> chosen(choice.calendar)

                    is ChooseResult.NeedsConfirmation -> {
                        // A calendar already created is chosen on confirmation, not created a second time.
                        val created = choice.created
                        val pending = if (created != null) {
                            PendingChoice.Choose(created, choice.count, created = true)
                        } else {
                            PendingChoice.Create(trimmed, choice.count)
                        }
                        screen.update { it.copy(pending = pending) }
                    }
                }
            }
        }
    }

    /** Stops using the plan calendar, asking first when it has pending changes. */
    fun stop(confirmed: Boolean = false) {
        viewModelScope.launch {
            when (val result = calendars.stopUsing(confirmed)) {
                StopResult.Stopped -> screen.update { it.copy(done = true) }
                is StopResult.NeedsConfirmation -> screen.update { it.copy(pending = PendingChoice.Stop(result.count)) }
            }
        }
    }

    /** Answers the confirmation of a pending choice. */
    fun answer(confirmed: Boolean) {
        val pending = screen.value.pending ?: return
        screen.update { it.copy(pending = null) }
        if (!confirmed) return
        when (pending) {
            is PendingChoice.Choose -> choose(pending.calendar, confirmed = true, created = pending.created)
            is PendingChoice.Create -> create(pending.name, confirmed = true)
            is PendingChoice.Stop -> stop(confirmed = true)
        }
    }

    /** Hides the notice that creating a calendar failed. */
    fun dismissCreateFailed() = screen.update { it.copy(createFailed = false) }

    /** Notes that the share screen opens above this one, so that the calendars are read again on the way back. */
    fun sharing() {
        refreshWhenShown = true
    }

    /** Reads the calendars again when the user comes back from sharing, so that new shares show their symbol. */
    fun shown() {
        if (!refreshWhenShown) return
        refreshWhenShown = false
        load(quietly = true)
    }

    /** Ends the offer to share the calendar just created; the screen then goes back to the plan. */
    fun dismissShareNow() = screen.update { it.copy(created = null, done = true) }

    /** After a choice: a [created] calendar is offered for sharing first, otherwise the screen goes back. */
    private fun chosen(created: PlanCalendar? = null) {
        sync.afterLocalChange()
        screen.update { if (created != null) it.copy(created = created) else it.copy(done = true) }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
