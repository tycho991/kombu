package io.github.tycho991.kombu.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.EditResult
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
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.shoppingcatalog.PastItem
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import io.github.tycho991.kombu.stores.SortingStore
import io.github.tycho991.kombu.stores.StoreOrderSource
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.ui.sync.SyncLight
import io.github.tycho991.kombu.ui.sync.syncLight
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** The quantity [typed] for an item already on the list, and the [sum] it would have with it (design D6). */
data class Addition(val typed: ShoppingQuantity, val sum: ShoppingQuantity)

/** Why Kombu could not store an edit (design D2 of atomic-item-edits). */
enum class RefusalReason { CONFLICT, READ_ONLY, LIST_GONE, NOT_FOUND }

/** An edit of the item [name] that Kombu did not store, for [reason] (spec "Refused edits are pointed out"). */
data class Refused(val name: String, val reason: RefusalReason)

/** A name the input field suggests, with the [category] the item would get (design D3 of thumb-reach-layout). */
data class ItemSuggestion(val name: String, val category: String?)

/** The name, the category or none, and the stored quantity or none of an item, as its details show them. */
data class ItemValues(val name: String, val category: String?, val quantity: String?)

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
    /** Every done item of the list, the latest ticked off first, to reopen one (design D5 of shopping-suggestions). */
    val bought: List<ShoppingItem> = emptyList(),
    /** The suggestions for the input field while it is focused (design D6 of thumb-reach-layout). */
    val suggestions: List<ItemSuggestion> = emptyList(),
    /** The categories used in the list, for the details. */
    val categories: List<String> = emptyList(),
    /** The open list's counts. */
    val counts: ListStatus? = null,
    val lastSuccessAt: Long? = null,
    val problem: SyncProblem? = null,
    val running: Boolean = false,
    /** An open item the user tried to add again, to point out. */
    val duplicate: ShoppingItem? = null,
    /** What adding to [duplicate] would do, or `null` when the quantities do not add up. */
    val addition: Addition? = null,
    /** An item deleted on the screen whose deletion can still be undone. */
    val deleting: ShoppingItem? = null,
    /** A gone list with pending changes the user asked to stop using, waiting for confirmation. */
    val confirmStop: Int? = null,
    /** The latest edit Kombu refused to store, to point out once. */
    val refused: Refused? = null,
    /** The status light of the open list's sync (design D7 of shopping-list-layout). */
    val light: SyncLight = SyncLight(),
    /** The store whose learned order sorts the groups now, or `null` for the usual order (design D5 of store-order). */
    val sortedFor: String? = null,
    /** The catalog groups' order, for the category symbols; `null` while the catalogs load. */
    val groupOrder: GroupOrder? = null,
    /** The catalog of the app language, for the group names in the category grid; `null` while it loads. */
    val catalog: ShoppingCatalog? = null,
    /** The items of every chosen list, to learn the unit of a quantity (design D4 of item-details-redesign). */
    val everyList: List<ShoppingItem> = emptyList(),
    /** The groups hidden from the category grid on this device (design D7 of item-details-redesign). */
    val hiddenGroups: Set<CatalogGroup> = emptySet(),
    /**
     * The most likely quantity per name in the open list's purchase history, under the name of its latest tick-off
     * (design D4 of smarter-quantities).
     */
    val likelyQuantities: Map<String, ShoppingQuantity> = emptyMap(),
) {
    /** Whether the user may add, tick off and edit items. */
    val editable: Boolean get() = list != null && list.writable && list.state == TaskListState.ACTIVE
}

/**
 * The shopping list (design D2, D3 and D7 of shopping-list): groups the open items by category, keeps the items
 * ticked off in the last 24 hours, and stores every edit at once, also without network. It suggests the most likely
 * and the matching items from the purchase history and the catalog (design D6 of thumb-reach-layout), reopens items
 * bought before, and gives new items a category (design D5 and D6 of shopping-suggestions).
 *
 * @param clock the current time in epoch milliseconds.
 */
// Each public function is one action of the shopping screen, and the private ones keep every edit on one path;
// splitting the view model would split the one screen state they all change.
@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel(
    private val tasks: TaskRepository,
    private val taskLists: TaskListRepository,
    private val preferences: ShoppingPreferences,
    private val sync: SyncControl,
    status: Flow<TaskSyncStatus>,
    private val catalogs: ShoppingCatalogs,
    locale: Locale,
    private val clock: () -> Long,
    /**
     * The store of the current visit, which a tick records (design D3 of store-detection), learns from and sorts by
     * (design D4 of store-order).
     */
    private val stores: StoreOrderSource = StoreOrderSource.None,
) : ViewModel() {
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    private val grouping = ItemGrouping(collator)
    private val screen = MutableStateFlow(Screen())
    private val language = CatalogLanguage.of(locale)
    private val catalog = MutableStateFlow<ShoppingCatalog?>(null)
    private val order = MutableStateFlow<GroupOrder?>(null)
    private val adder = ItemAdder(tasks, catalogs, language, collator)

    init {
        viewModelScope.launch {
            catalog.value = catalogs.catalog(language)
            order.value = catalogs.order()
        }
    }

    private val open: Flow<LocalTaskList?> = combine(taskLists.lists(), preferences.lastListId) { lists, last ->
        lists.firstOrNull { it.localId == last } ?: lists.firstOrNull()
    }

    private val items: Flow<List<ShoppingItem>> =
        open.flatMapLatest { list -> list?.let { tasks.items(it.localId) } ?: flowOf(emptyList()) }

    private val sorting: Flow<SortingStore?> =
        open.flatMapLatest { list -> list?.let { stores.sorting(it.localId) } ?: flowOf(null) }

    /** The chosen lists, the open one, its items and the store that sorts them. */
    private data class Rows(
        val lists: List<LocalTaskList>,
        val list: LocalTaskList?,
        val items: List<ShoppingItem>,
        val sorting: SortingStore?,
    )

    /**
     * What the suggestions are made of besides the open list's items; the [past] items are weighted once per change
     * of the purchase history, not on every keystroke.
     */
    private class Sources(
        val catalog: ShoppingCatalog?,
        val order: GroupOrder?,
        val past: List<PastItem>,
        val everyList: List<ShoppingItem>,
        val hidden: Set<CatalogGroup>,
        val likely: Map<String, ShoppingQuantity>,
    )

    private val sources: Flow<Sources> = combine(
        catalog,
        order,
        open.flatMapLatest { list -> list?.let { tasks.purchases(it.localId) } ?: flowOf(emptyList()) },
        tasks.items(null),
        preferences.hiddenGroups,
    ) { catalog, order, purchases, everyList, hidden ->
        val now = clock()
        Sources(
            catalog,
            order,
            pastItems(purchases, now, collator),
            everyList,
            hidden,
            likelyQuantities(purchases, now, collator),
        )
    }

    /** The state of the screen. */
    val state: StateFlow<ShoppingUiState> =
        combine(
            combine(taskLists.lists(), open, items, sorting, ::Rows),
            status,
            sync.running,
            screen,
            sources,
        ) { listRows, synced, running, current, sources ->
            val (lists, list, rows) = listRows
            val store = listRows.sorting
            val order = sources.order
            val visible = rows.filter { it.localId != current.deleting?.localId }
            val now = clock()
            val counts = synced.lists.firstOrNull { it.list.localId == list?.localId }
            val (bought, openItems) = visible.partition { it.completed }
            val history = bought.sortedWith(compareBy(nullsLast(reverseOrder())) { it.completedAt })
            val grouped = grouping.grouped(openItems, order, store?.order)
            ShoppingUiState(
                loading = false,
                lists = lists,
                list = list,
                groups = grouped.groups,
                sortedFor = store?.name?.takeIf { grouped.learned },
                done = history.filter { it.completedAt?.let { at -> now - at <= DONE_WINDOW_MILLIS } == true },
                bought = history,
                categories = visible.flatMap { it.categories }.distinctBy { collator.getCollationKey(it) }
                    .sortedWith(collator),
                counts = counts,
                light = syncLight(
                    running = running,
                    problem = synced.problem,
                    pending = counts?.pending ?: 0,
                    // Conflicts, and changes the server refused, deletions included, which the rows no longer show.
                    attention = (counts?.conflicts ?: 0) + (counts?.refused ?: 0),
                ),
                lastSuccessAt = synced.lastSuccessAt,
                problem = synced.problem,
                running = running,
                duplicate = current.duplicate,
                addition = current.addition,
                deleting = current.deleting,
                confirmStop = current.confirmStop,
                refused = current.refused,
                groupOrder = order,
                catalog = sources.catalog,
                everyList = sources.everyList,
                hiddenGroups = sources.hidden,
                likelyQuantities = sources.likely,
            ).let { shown ->
                val typed = ShoppingQuantity.fromInput(current.input).second
                val offered = current.focused && shown.editable
                shown.copy(
                    suggestions = if (offered && list != null) {
                        // A done item another client stored without its time counts last, as it did before.
                        val past = sources.past + history.filter { it.completedAt == null }
                            .map { PastItem(it.summary, weight = 0.0, lastBoughtAt = 0L) }
                        suggestions(typed, list.localId, past, openItems, sources.everyList, sources.catalog, collator)
                    } else {
                        emptyList()
                    },
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ShoppingUiState())

    /** Opens the list [listId] and remembers it. */
    fun select(listId: Long) {
        viewModelScope.launch { preferences.setLastListId(listId) }
    }

    /**
     * Adds an item from [text] to the open list, with a quantity typed in front of the name (design D6 of
     * shopping-quantities), or the [suggestion] the user chose with that quantity (design D8 of shopping-suggestions).
     * A name among the done items opens the one ticked off last again (design D5); a new item gets its category from
     * the household's lists or the catalog (design D6). Returns `false` when nothing was added, because the name is
     * empty or already open in the list, which the screen then points out, offering to add the quantity where it
     * adds up.
     */
    fun add(text: String, suggestion: String? = null): Boolean {
        val (typed, typedName) = ShoppingQuantity.fromInput(text)
        val name = suggestion ?: typedName
        val current = state.value
        val list = current.list
        val existing = current.groups.flatMap { it.items }.firstOrNull { collator.equals(it.summary, name) }
        screen.value = screen.value.copy(duplicate = existing, addition = existing?.let { addition(it, typed) })
        val possible = name.isNotEmpty() && current.editable && existing == null
        if (!possible || list == null) return false
        edit(name) { adder.add(list.localId, name, typed, current.bought) }
        return true
    }

    /** Tells the input field's [text] and whether it is [focused], for the suggestions (design D8). */
    fun input(text: String, focused: Boolean) {
        screen.value = screen.value.copy(input = text, focused = focused)
    }

    /** Ticks [item] off, or opens it again when it is done. */
    fun toggle(item: ShoppingItem) {
        edit(item.summary) {
            val edit = when {
                item.completed -> TaskEdit.Reopen
                else -> stores.currentStore()?.let(TaskEdit::CompleteIn) ?: TaskEdit.Complete
            }
            tasks.change(item.localId, edit).also { result ->
                // The first tick of a category in a linked store teaches its order (design D4 of store-order).
                if (!item.completed && result is EditResult.Done) item.category?.let { stores.ticked(item.listId, it) }
            }
        }
    }

    /**
     * Stores the details of [item] in one change, so that they are stored together or not at all (design D1 of
     * atomic-item-edits): only what the user changed from the values the details [opened] with to the [edited] ones.
     * A field the user left alone is not written, so a change a sync brought in meanwhile stays; while the category is
     * left alone, so do the further categories another client gave the item. A new category replaces all of them, as
     * Kombu gives an item one category.
     */
    fun save(item: ShoppingItem, opened: ItemValues, edited: ItemValues) {
        val newName = edited.name.trim()
        val newCategory = edited.category?.trim()?.takeIf { it.isNotEmpty() }
        val renamed = edited.name != opened.name && newName.isNotEmpty() && newName != item.summary
        val edits = listOfNotNull(
            TaskEdit.Rename(newName).takeIf { renamed },
            TaskEdit.SetCategories(listOfNotNull(newCategory)).takeIf { edited.category != opened.category },
            TaskEdit.SetQuantity(edited.quantity).takeIf {
                edited.quantity != opened.quantity && edited.quantity != item.quantity
            },
        )
        if (edits.isEmpty()) return
        edit(item.summary) { tasks.change(item.localId, *edits.toTypedArray()) }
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
        // An item that no longer exists is gone either way: no notice (spec "Item deleted elsewhere").
        if (!undone) edit(item.summary, notFoundIsDone = true) { tasks.delete(item.localId) }
    }

    /** Ends pointing out the item already on the list; [added] gives it the sum of the offered addition. */
    fun endDuplicate(added: Boolean) {
        val item = screen.value.duplicate
        val addition = screen.value.addition
        screen.value = screen.value.copy(duplicate = null, addition = null)
        if (added && item != null && addition != null) {
            edit(item.summary) { tasks.change(item.localId, TaskEdit.SetQuantity(addition.sum.toStored())) }
        }
    }

    /**
     * Ends pointing out the refused edit [shown], once its notice was shown. A newer refusal that arrived meanwhile
     * stays, so its notice still shows.
     */
    fun endRefusal(shown: Refused) {
        screen.update { if (it.refused == shown) it.copy(refused = null) else it }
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

    private data class Screen(
        val input: String = "",
        val focused: Boolean = false,
        val duplicate: ShoppingItem? = null,
        val addition: Addition? = null,
        val deleting: ShoppingItem? = null,
        val confirmStop: Int? = null,
        val refused: Refused? = null,
    )

    /**
     * Stores an edit of the item [name] with [block] (design D2 of atomic-item-edits): a stored edit lets the sync
     * know, so that it is uploaded soon; a refused one becomes the notice [ShoppingUiState.refused], replacing an older
     * one. With [notFoundIsDone], a missing item counts as done without a notice, and nothing is synced for it.
     */
    private fun edit(name: String, notFoundIsDone: Boolean = false, block: suspend () -> EditResult) {
        viewModelScope.launch {
            val result = block()
            if (result is EditResult.Done) {
                sync.afterLocalChange()
            } else if (!(notFoundIsDone && result == EditResult.NotFound)) {
                result.refusal()?.let { reason -> screen.value = screen.value.copy(refused = Refused(name, reason)) }
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** How long ticked-off items stay in "Done" (spec "Ticking off"). */
        const val DONE_WINDOW_MILLIS = 24 * 60 * 60 * 1_000L
    }
}

/**
 * Adding [typed], or one piece without it, to [existing], which counts as one piece without a quantity (spec
 * "Adding to an item already on the list"); an existing value Kombu cannot read adds up to nothing.
 */
private fun addition(existing: ShoppingItem, typed: ShoppingQuantity?): Addition? {
    val have = existing.quantity?.let(ShoppingQuantity::parse)
        ?: ShoppingQuantity.ONE.takeIf { existing.quantity == null }
    val adding = typed ?: ShoppingQuantity.ONE
    return have?.plus(adding)?.let { Addition(adding, it) }
}

/** The reason of a refused edit, or `null` when it was stored. */
private fun EditResult.refusal(): RefusalReason? = when (this) {
    is EditResult.Done -> null
    EditResult.InConflict -> RefusalReason.CONFLICT
    EditResult.ReadOnly -> RefusalReason.READ_ONLY
    EditResult.ListGone -> RefusalReason.LIST_GONE
    EditResult.NotFound -> RefusalReason.NOT_FOUND
}
