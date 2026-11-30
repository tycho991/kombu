package io.github.tycho991.kombu.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.ListStatus
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.StopResult
import io.github.tycho991.kombu.data.tasks.TaskEdit
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** The open items of one category; [category] is `null` for the items without one. */
data class ItemGroup(val category: String?, val items: List<ShoppingItem>)

/** What the shopping list shows (spec shopping-list). */
data class ShoppingUiState(
    val loading: Boolean = true,
    /** The chosen lists, for the title menu. */
    val lists: List<LocalTaskList> = emptyList(),
    /** The open list, or `null` when none is chosen. */
    val list: LocalTaskList? = null,
    val groups: List<ItemGroup> = emptyList(),
    /** Items ticked off in the last 24 hours, the latest first. */
    val done: List<ShoppingItem> = emptyList(),
    /** The categories used in the list, for the details. */
    val categories: List<String> = emptyList(),
    /** The open list's counts. */
    val counts: ListStatus? = null,
    val lastSuccessAt: Long? = null,
    val problem: SyncProblem? = null,
    val running: Boolean = false,
    /** An open item the user tried to add again, to point out. */
    val duplicate: ShoppingItem? = null,
    /** An item deleted on the screen whose deletion can still be undone. */
    val deleting: ShoppingItem? = null,
    /** A gone list with pending changes the user asked to stop using, waiting for confirmation. */
    val confirmStop: Int? = null,
) {
    /** Whether the user may add, tick off and edit items. */
    val editable: Boolean get() = list != null && list.writable && list.state == TaskListState.ACTIVE
}

/**
 * The shopping list (design D2, D3 and D7 of shopping-list): groups the open items by category, keeps the items
 * ticked off in the last 24 hours, and stores every edit at once, also without network.
 *
 * @param clock the current time in epoch milliseconds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel(
    private val tasks: TaskRepository,
    private val taskLists: TaskListRepository,
    private val preferences: ShoppingPreferences,
    private val sync: SyncControl,
    status: Flow<TaskSyncStatus>,
    locale: Locale,
    private val clock: () -> Long,
) : ViewModel() {
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    private val grouping = ItemGrouping(collator)
    private val screen = MutableStateFlow(Screen())

    private val open: Flow<LocalTaskList?> = combine(taskLists.lists(), preferences.lastListId) { lists, last ->
        lists.firstOrNull { it.localId == last } ?: lists.firstOrNull()
    }

    private val items: Flow<List<ShoppingItem>> =
        open.flatMapLatest { list -> list?.let { tasks.items(it.localId) } ?: flowOf(emptyList()) }

    /** The state of the screen. */
    val state: StateFlow<ShoppingUiState> =
        combine(combine(taskLists.lists(), open, items, ::Triple), status, sync.running, screen) {
                (lists, list, rows),
                synced,
                running,
                current,
            ->
            val visible = rows.filter { it.localId != current.deleting?.localId }
            val now = clock()
            ShoppingUiState(
                loading = false,
                lists = lists,
                list = list,
                groups = grouping.groups(visible.filter { !it.completed }),
                done = visible
                    .filter { it.completed && it.completedAt?.let { at -> now - at <= DONE_WINDOW_MILLIS } == true }
                    .sortedByDescending { it.completedAt },
                categories = visible.flatMap { it.categories }.distinctBy { collator.getCollationKey(it) }
                    .sortedWith(collator),
                counts = synced.lists.firstOrNull { it.list.localId == list?.localId },
                lastSuccessAt = synced.lastSuccessAt,
                problem = synced.problem,
                running = running,
                duplicate = current.duplicate,
                deleting = current.deleting,
                confirmStop = current.confirmStop,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ShoppingUiState())

    /** Opens the list [listId] and remembers it. */
    fun select(listId: Long) {
        viewModelScope.launch { preferences.setLastListId(listId) }
    }

    /**
     * Adds an item named [text] to the open list; returns `false` when nothing was added, because the name is
     * empty or already open in the list, which the screen then points out.
     */
    fun add(text: String): Boolean {
        val name = text.trim()
        val current = state.value
        val list = current.list
        val existing = current.groups.flatMap { it.items }.firstOrNull { collator.equals(it.summary, name) }
        screen.value = screen.value.copy(duplicate = existing)
        val possible = name.isNotEmpty() && current.editable && existing == null
        if (!possible || list == null) return false
        edit { tasks.create(list.localId, name) }
        return true
    }

    /** Ticks [item] off, or opens it again when it is done. */
    fun toggle(item: ShoppingItem) {
        edit { tasks.change(item.localId, if (item.completed) TaskEdit.Reopen else TaskEdit.Complete) }
    }

    /** Stores the details of [item]: its new [name] and its only [category], or none. */
    fun save(item: ShoppingItem, name: String, category: String?) {
        val newName = name.trim()
        val newCategory = category?.trim()?.takeIf { it.isNotEmpty() }
        val renamed = newName.isNotEmpty() && newName != item.summary
        val recategorised = newCategory != item.category || (item.categories.size > 1 && newCategory != null)
        if (!renamed && !recategorised) return
        edit {
            if (renamed) tasks.change(item.localId, TaskEdit.Rename(newName))
            if (recategorised) tasks.change(item.localId, TaskEdit.SetCategories(listOfNotNull(newCategory)))
        }
    }

    /** Hides [item] until the deletion is final or undone (design D3). */
    fun delete(item: ShoppingItem) {
        endDeletion(undone = false)
        screen.value = screen.value.copy(deleting = item)
    }

    /** Ends the deletion of the hidden item: brings it back when [undone], deletes it for good otherwise. */
    fun endDeletion(undone: Boolean) {
        val item = screen.value.deleting ?: return
        screen.value = screen.value.copy(deleting = null)
        if (!undone) edit { tasks.delete(item.localId) }
    }

    /** Forgets the item pointed out as already on the list. */
    fun clearDuplicate() {
        screen.value = screen.value.copy(duplicate = null)
    }

    /** Syncs at once. */
    fun syncNow() {
        sync.syncNow()
    }

    /** Stops using the open list; with pending changes, only after [answerStop] (spec "Read-only and gone lists"). */
    fun stopUsing() {
        val list = state.value.list ?: return
        viewModelScope.launch {
            val result = taskLists.stopUsing(list.localId)
            if (result is StopResult.NeedsConfirmation) screen.value = screen.value.copy(confirmStop = result.count)
        }
    }

    /** Answers the confirmation to stop using the open list: [confirmed] loses its pending changes. */
    fun answerStop(confirmed: Boolean) {
        val list = state.value.list ?: return
        screen.value = screen.value.copy(confirmStop = null)
        if (confirmed) viewModelScope.launch { taskLists.stopUsing(list.localId, confirmed = true) }
    }

    private fun edit(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            sync.afterLocalChange()
        }
    }

    private data class Screen(
        val duplicate: ShoppingItem? = null,
        val deleting: ShoppingItem? = null,
        val confirmStop: Int? = null,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** How long ticked-off items stay in "Done" (spec "Ticking off"). */
        const val DONE_WINDOW_MILLIS = 24 * 60 * 60 * 1_000L
    }
}
