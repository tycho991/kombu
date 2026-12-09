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

    /** Choosing [list] instead of the current one. */
    data class Choose(val list: TaskList, override val count: Int) : PendingChoreList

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
)

/** Choosing, creating and stopping the chore list (spec household-chores, "Choosing the chore list"). */
class ChoreListsViewModel(private val choreLists: ChoreListRepository, private val sync: SyncControl) : ViewModel() {
    private val screen = MutableStateFlow(ChoreListsUiState())

    /** The state of the screen. */
    val state: StateFlow<ChoreListsUiState> =
        combine(screen, choreLists.list()) { current, chosen -> current.copy(current = chosen) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChoreListsUiState())

    init {
        refresh()
    }

    /** Loads the account's lists from the server. */
    fun refresh() {
        screen.update { it.copy(loading = true) }
        viewModelScope.launch {
            when (val result = choreLists.availableLists()) {
                is NextcloudResult.Success -> screen.update {
                    it.copy(
                        loading = false,
                        loadError = null,
                        lists = result.value,
                    )
                }

                is NextcloudResult.Failure -> screen.update { it.copy(loading = false, loadError = result.error) }
            }
        }
    }

    /** Uses [list] for the chores, asking first when the current one has pending changes. */
    fun choose(list: TaskList, confirmed: Boolean = false) {
        viewModelScope.launch { handle(choreLists.choose(list, confirmed)) { PendingChoreList.Choose(list, it) } }
    }

    /** Creates a list named [name] and uses it, asking first when the current one has pending changes. */
    fun create(name: String, confirmed: Boolean = false) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val result = choreLists.create(trimmed, confirmed)
            handle(result) { count ->
                // A list already created is chosen on confirmation, not created a second time.
                val created = (result as? ChoreListResult.NeedsConfirmation)?.created
                if (created != null) {
                    PendingChoreList.Choose(created, count)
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
            is PendingChoreList.Choose -> choose(pending.list, confirmed = true)
            is PendingChoreList.Create -> create(pending.name, confirmed = true)
            is PendingChoreList.Stop -> stop(confirmed = true)
        }
    }

    /** Hides the notice that creating a list failed or that a list is used for shopping. */
    fun dismissNotice() = screen.update { it.copy(createFailed = false, usedForShopping = false) }

    private fun handle(result: ChoreListResult, pending: (Int) -> PendingChoreList) {
        when (result) {
            is ChoreListResult.Chosen -> {
                sync.afterLocalChange()
                screen.update { it.copy(done = true) }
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
