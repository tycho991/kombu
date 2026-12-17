package io.github.tycho991.kombu.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.tasks.AvailableList
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.StopResult
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row of "Manage lists". */
data class ManagedList(
    /** The list's name, or `null` when the server has none. */
    val name: String?,
    /** The color as ARGB, or `null`. */
    val color: Int?,
    /** Whether Kombu uses the list on this device. */
    val chosen: Boolean,
    /** Whether the account owns the list; `false` when another account shares it with this one. */
    val owned: Boolean,
    /** The display name of the owner of a list another account shares, when the server reported it. */
    val ownerName: String?,
    /** Whether the account shares its own list with other accounts. */
    val sharedByMe: Boolean,
    /** Whether the account may only read the list. */
    val readOnly: Boolean,
    /** Whether a chosen list is no longer among the account's lists. */
    val gone: Boolean,
    /** The list on the server, to choose it; `null` for a list only known on the device. */
    val remote: TaskList?,
    /** The list on the device, to stop using it; `null` when it is not chosen. */
    val local: LocalTaskList?,
    /** Whether the list is the chore list, which cannot be chosen for shopping (design D1 of household-chores). */
    val usedForChores: Boolean = false,
) {
    /** The address of the list on the server. */
    val href: String? get() = remote?.href?.toString() ?: local?.href

    /**
     * Whether the user may share the list from Kombu: the account owns it, may change it and the server still has it
     * (spec sharing, "Sharing a list from Kombu").
     */
    val shareable: Boolean get() = owned && !readOnly && !gone && href != null
}

/** What the "Manage lists" screen shows (design D4 of shopping-list). */
data class ManageListsUiState(
    val loading: Boolean = true,
    /** Whether the account's lists could not be loaded, for example without network. */
    val offline: Boolean = false,
    val lists: List<ManagedList> = emptyList(),
    /** A list to stop using that has this many pending changes, waiting for the user's confirmation. */
    val confirmStop: Pair<LocalTaskList, Int>? = null,
    /** Whether creating a list failed. */
    val createFailed: Boolean = false,
    /** A list just created, which the user is offered to share now (spec sharing, "Sharing a new list"). */
    val created: LocalTaskList? = null,
)

/** Choosing, creating and stopping lists (spec shopping-list, "Managing lists"). */
class ManageListsViewModel(private val lists: TaskListRepository, private val sync: SyncControl) : ViewModel() {
    private val available = MutableStateFlow<List<AvailableList>?>(null)
    private val screen = MutableStateFlow(ManageListsUiState())
    private var refreshWhenShown = false

    /** The state of the screen. */
    val state: StateFlow<ManageListsUiState> =
        combine(screen, available, lists.lists()) { current, remote, chosen ->
            current.copy(lists = rows(remote, chosen))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ManageListsUiState())

    init {
        refresh()
    }

    /** Loads the account's lists from the server. */
    fun refresh() {
        screen.value = screen.value.copy(loading = true)
        viewModelScope.launch {
            val result = lists.availableLists()
            available.value = (result as? NextcloudResult.Success)?.value ?: available.value
            screen.value = screen.value.copy(loading = false, offline = result is NextcloudResult.Failure)
        }
    }

    /** Chooses the list of [row], or stops using it when it is chosen. */
    fun toggle(row: ManagedList) {
        if (row.usedForChores) return
        val local = row.local
        if (local != null) {
            stop(local, confirmed = false)
        } else {
            val remote = row.remote ?: return
            viewModelScope.launch {
                lists.choose(remote)
                sync.afterLocalChange()
            }
        }
    }

    /** Creates a list named [name] and uses it. */
    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val result = lists.createList(trimmed)
            screen.value = screen.value.copy(
                createFailed = result is NextcloudResult.Failure,
                created = (result as? NextcloudResult.Success)?.value,
            )
            if (result is NextcloudResult.Success) {
                sync.afterLocalChange()
                refresh()
            }
        }
    }

    /** Stops using the list waiting for confirmation, losing its pending changes. */
    fun confirmStop() {
        val (list, _) = screen.value.confirmStop ?: return
        screen.value = screen.value.copy(confirmStop = null)
        stop(list, confirmed = true)
    }

    /** Keeps the list waiting for confirmation. */
    fun cancelStop() {
        screen.value = screen.value.copy(confirmStop = null)
    }

    /** Notes that the share screen opens above this one, so that the lists are read again on the way back. */
    fun sharing() {
        refreshWhenShown = true
    }

    /** Reads the lists again when the user comes back from the share screen, so that new shares show their symbol. */
    fun shown() {
        if (!refreshWhenShown) return
        refreshWhenShown = false
        refresh()
    }

    /** Hides the offer to share the list just created. */
    fun dismissShareNow() {
        screen.value = screen.value.copy(created = null)
    }

    /** Hides the notice that creating a list failed. */
    fun dismissCreateFailed() {
        screen.value = screen.value.copy(createFailed = false)
    }

    private fun stop(list: LocalTaskList, confirmed: Boolean) {
        viewModelScope.launch {
            val result = lists.stopUsing(list.localId, confirmed)
            if (result is StopResult.NeedsConfirmation) {
                screen.value = screen.value.copy(confirmStop = list to result.count)
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** The server's lists with their choice, then the chosen lists the server did not report (gone or offline). */
        fun rows(remote: List<AvailableList>?, chosen: List<LocalTaskList>): List<ManagedList> {
            val byHref = chosen.associateBy { it.href }
            val fromServer = remote.orEmpty().map { available ->
                val list = available.list
                ManagedList(
                    name = list.name,
                    color = list.color,
                    chosen = available.chosen,
                    owned = list.owned,
                    ownerName = list.ownerName,
                    sharedByMe = list.sharedByMe,
                    readOnly = !list.writable,
                    gone = false,
                    remote = list,
                    local = byHref[list.href.toString()],
                    usedForChores = available.usedFor == TaskListPurpose.CHORES,
                )
            }
            val reported = fromServer.mapNotNull { it.remote?.href?.toString() }.toSet()
            val onlyHere = chosen.filter { it.href !in reported }.map { local ->
                ManagedList(
                    name = local.name,
                    color = local.color,
                    chosen = true,
                    owned = local.owned,
                    ownerName = local.ownerName,
                    sharedByMe = local.sharedByMe,
                    readOnly = !local.writable,
                    gone = remote != null,
                    remote = null,
                    local = local,
                )
            }
            return fromServer + onlyHere
        }
    }
}
