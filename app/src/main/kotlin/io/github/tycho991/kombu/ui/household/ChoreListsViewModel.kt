package io.github.tycho991.kombu.ui.household

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.tasks.AvailableList
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreListResult
import io.github.tycho991.kombu.data.tasks.LocalTaskList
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

/** A change of the chore list that waits for the user's confirmation (spec "Changing the chore list asks first"). */
sealed interface PendingChoreList {
    /** The number of tasks whose pending changes or conflicts would be lost. */
    val count: Int

    /** Choosing [list] instead of the current one; [created] when the user has just created it. */
    data class Choose(val list: TaskList, override val count: Int, val created: Boolean = false) : PendingChoreList

    /** Creating a list named [name] and using it. */
    data class Create(val name: String, override val count: Int) : PendingChoreList

    /** Stopping the use of the chore list. */
    data class Stop(override val count: Int) : PendingChoreList
}

/** What the chore list choice shows (design D12 of household-chores). */
data class ChoreListsUiState(
    val loading: Boolean = true,
    /** Why the account's lists could not be loaded, or `null`. */
    val loadError: NextcloudError? = null,
    val lists: List<AvailableList> = emptyList(),
    /** The chore list on this device, also when the server no longer lists it. */
    val current: LocalTaskList? = null,
    val pending: PendingChoreList? = null,
    val createFailed: Boolean = false,
    /** A list the user tried to choose that is used for shopping. */
    val usedForShopping: Boolean = false,
    /** Whether a choice was made, so that the screen goes back to the area. */
    val done: Boolean = false,
    /** A list just created and chosen, which the user is offered to share now (spec sharing, "Sharing a new list"). */
    val created: LocalTaskList? = null,
)

/** Choosing, creating and stopping the chore list (spec household-chores, "Choosing the chore list"). */
class ChoreListsViewModel(private val choreLists: ChoreListRepository, private val sync: SyncControl) : ViewModel() {
    private val screen = MutableStateFlow(ChoreListsUiState())
    private var refreshWhenShown = false

    /** The state of the screen. */
    val state: StateFlow<ChoreListsUiState> =
        combine(screen, choreLists.list()) { current, chosen -> current.copy(current = chosen) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChoreListsUiState())

    init {
        refresh()
    }

    /** Loads the account's lists from the server. */
    fun refresh() = load(quietly = false)

    /**
     * Loads the lists; [quietly] keeps the lists shown during the load and also when it fails, as after coming back
     * from sharing (design D4 of tag-scan-keeps-screens).
     */
    private fun load(quietly: Boolean) {
        if (!quietly) screen.update { it.copy(loading = true) }
        viewModelScope.launch {
            when (val result = choreLists.availableLists()) {
                // A quiet load leaves a load the user started alone while it runs.
                is NextcloudResult.Success -> screen.update {
                    val running = quietly && it.loading
                    it.copy(
                        loading = running,
                        loadError = if (running) it.loadError else null,
                        lists = result.value,
                    )
                }

                is NextcloudResult.Failure ->
                    if (!quietly) screen.update { it.copy(loading = false, loadError = result.error) }
            }
        }
    }

    /**
     * Uses [list] for the chores, asking first when the current one has pending changes; a list the user has just
     * [created] is then offered for sharing.
     */
    fun choose(list: TaskList, confirmed: Boolean = false, created: Boolean = false) {
        viewModelScope.launch {
            handle(choreLists.choose(list, confirmed), created) { PendingChoreList.Choose(list, it, created) }
        }
    }

    /** Creates a list named [name] and uses it, asking first when the current one has pending changes. */
    fun create(name: String, confirmed: Boolean = false) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val result = choreLists.create(trimmed, confirmed)
            handle(result, created = true) { count ->
                // A list already created is chosen on confirmation, not created a second time.
                val created = (result as? ChoreListResult.NeedsConfirmation)?.created
                if (created != null) {
                    PendingChoreList.Choose(created, count, created = true)
                } else {
                    PendingChoreList.Create(trimmed, count)
                }
            }
        }
    }

    /** Stops using the chore list, asking first when it has pending changes. */
    fun stop(confirmed: Boolean = false) {
        viewModelScope.launch {
            when (val result = choreLists.stopUsing(confirmed)) {
                StopResult.Stopped -> screen.update { it.copy(done = true) }

                is StopResult.NeedsConfirmation -> screen.update {
                    it.copy(
                        pending = PendingChoreList.Stop(result.count),
                    )
                }
            }
        }
    }

    /** Answers the confirmation of a pending choice. */
    fun answer(confirmed: Boolean) {
        val pending = screen.value.pending ?: return
        screen.update { it.copy(pending = null) }
        if (!confirmed) return
        when (pending) {
            is PendingChoreList.Choose -> choose(pending.list, confirmed = true, created = pending.created)
            is PendingChoreList.Create -> create(pending.name, confirmed = true)
            is PendingChoreList.Stop -> stop(confirmed = true)
        }
    }

    /** Hides the notice that creating a list failed or that a list is used for shopping. */
    fun dismissNotice() = screen.update { it.copy(createFailed = false, usedForShopping = false) }

    /** Notes that the share screen opens above this one, so that the lists are read again on the way back. */
    fun sharing() {
        refreshWhenShown = true
    }

    /** Reads the lists again when the user comes back from the share screen, so that new shares show their symbol. */
    fun shown() {
        if (!refreshWhenShown) return
        refreshWhenShown = false
        load(quietly = true)
    }

    /** Ends the offer to share the list just created; the screen then goes back to the area. */
    fun dismissShareNow() = screen.update { it.copy(created = null, done = true) }

    private fun handle(result: ChoreListResult, created: Boolean, pending: (Int) -> PendingChoreList) {
        when (result) {
            is ChoreListResult.Chosen -> {
                sync.afterLocalChange()
                // A new list is offered for sharing first; the screen goes back when the offer ends.
                screen.update { if (created) it.copy(created = result.list) else it.copy(done = true) }
            }

            is ChoreListResult.NeedsConfirmation -> screen.update { it.copy(pending = pending(result.count)) }

            ChoreListResult.UsedForShopping -> screen.update { it.copy(usedForShopping = true) }

            is ChoreListResult.Failed -> screen.update { it.copy(createFailed = true) }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
