package io.github.tycho991.kombu.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.tasks.CategoryEditResult
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.sameCategory
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** An own category of the list with the number of items that have it (spec "Managing the categories of a list"). */
data class OwnCategory(val name: String, val items: Int)

/** A catalog group with its [name] in the app language and whether it is [hidden] from the grid on this device. */
data class GroupRow(val group: CatalogGroup, val name: String, val hidden: Boolean)

/** What the category screen shows (design D8 of item-details-redesign). */
data class CategoriesUiState(
    /** The list whose categories are managed, or `null` while it loads or when it is no longer chosen. */
    val list: LocalTaskList? = null,
    val own: List<OwnCategory> = emptyList(),
    val groups: List<GroupRow> = emptyList(),
    /** The outcome of the latest rename or removal, to point out once. */
    val result: CategoryEditResult.Done? = null,
    /** Counts the outcomes, so that a second one equal to the first is still pointed out. */
    val resultNumber: Int = 0,
    /** Why the latest rename or removal was refused for the whole list, to point out once. */
    val refused: RefusalReason? = null,
    /** Counts the refusals, so that a second one equal to the first is still pointed out. */
    val refusalNumber: Int = 0,
) {
    /** Whether the own categories may be renamed and removed: the list exists and may be written. */
    val editable: Boolean get() = list != null && list.writable && list.state == TaskListState.ACTIVE
}

/**
 * The categories of the list [listId] (design D8 of item-details-redesign): its own categories with their item
 * counts, renaming and removing them in the whole list (design D6), and hiding catalog groups from the grid on this
 * device (design D7).
 */
class CategoriesViewModel(
    private val listId: Long,
    private val tasks: TaskRepository,
    taskLists: TaskListRepository,
    private val preferences: ShoppingPreferences,
    catalogs: ShoppingCatalogs,
    locale: Locale,
    private val sync: SyncControl,
) : ViewModel() {
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    private val language = CatalogLanguage.of(locale)
    private val catalog = MutableStateFlow<ShoppingCatalog?>(null)
    private val order = MutableStateFlow<GroupOrder?>(null)
    private val screen = MutableStateFlow(CategoriesUiState())

    init {
        viewModelScope.launch {
            catalog.value = catalogs.catalog(language)
            order.value = catalogs.order()
        }
    }

    private val loaded = combine(catalog, order, ::Pair)

    /** The state of the screen. */
    val state: StateFlow<CategoriesUiState> =
        combine(
            taskLists.lists(),
            tasks.items(listId),
            preferences.hiddenGroups,
            loaded,
            screen,
        ) { lists, items, hidden, (catalog, order), current ->
            current.copy(
                list = lists.firstOrNull { it.localId == listId },
                own = if (order == null) emptyList() else own(items, order),
                groups = catalog?.let { groups(it, hidden) }.orEmpty(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CategoriesUiState())

    /** Renames the own category [from] to [to] on every item of the list; a blank name changes nothing. */
    fun rename(from: String, to: String) {
        val name = to.trim()
        if (name.isNotEmpty() && name != from) edit(from, name)
    }

    /** Removes the own category [name] from every item of the list, once the user confirmed it. */
    fun remove(name: String) {
        edit(name, null)
    }

    /** Hides [group] from the category grid on this device when [hidden], or shows it again. */
    fun setHidden(group: CatalogGroup, hidden: Boolean) {
        viewModelScope.launch { preferences.setGroupHidden(group, hidden) }
    }

    /** Ends pointing out the outcome [shown] with the number [number], once its notice was shown. */
    fun endResult(shown: CategoryEditResult.Done, number: Int) {
        screen.update { if (it.result == shown && it.resultNumber == number) it.copy(result = null) else it }
    }

    /** Ends pointing out the refusal with the number [number], once its notice was shown. */
    fun endRefusal(number: Int) {
        screen.update { if (it.refusalNumber == number) it.copy(refused = null) else it }
    }

    private fun edit(from: String, to: String?) {
        viewModelScope.launch {
            when (val result = tasks.renameCategory(listId, from, to)) {
                is CategoryEditResult.Done -> {
                    if (result.changed > 0) sync.afterLocalChange()
                    screen.update { it.copy(result = result, resultNumber = it.resultNumber + 1) }
                }

                is CategoryEditResult.Refused -> screen.update {
                    it.copy(
                        refusalNumber = it.refusalNumber + 1,
                        refused = if (result.reason == EditResult.ReadOnly) {
                            RefusalReason.READ_ONLY
                        } else {
                            RefusalReason.LIST_GONE
                        },
                    )
                }
            }
        }
    }

    /** The own categories of [items] with the number of items that have each. */
    private fun own(items: List<ShoppingItem>, order: GroupOrder): List<OwnCategory> =
        ownCategories(items.flatMap { it.categories }, order, collator).map { name ->
            OwnCategory(name, items.count { item -> item.categories.any { sameCategory(it, name) } })
        }

    private fun groups(catalog: ShoppingCatalog, hidden: Set<CatalogGroup>): List<GroupRow> =
        CatalogGroup.entries.map { GroupRow(it, catalog.groupName(it), hidden = it in hidden) }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
