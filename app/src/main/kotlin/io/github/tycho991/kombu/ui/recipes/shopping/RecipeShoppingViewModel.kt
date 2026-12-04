package io.github.tycho991.kombu.ui.recipes.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.ingredientparser.Rational
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.ui.shopping.ItemAdder
import io.github.tycho991.kombu.ui.shopping.ShoppingCatalogs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** That [count] ingredients went to [list], for the message after adding (spec recipe-shopping, "After adding"). */
data class Added(val count: Int, val list: LocalTaskList)

/** What the sheet that adds a recipe to the shopping list shows (spec recipe-shopping). */
data class RecipeShoppingUiState(
    /** Whether the sheet is open. */
    val open: Boolean = false,
    /** The servings the ingredients are for, or `null` when the recipe states none or the rows are for meals. */
    val servings: Int? = null,
    /** The planned meals whose ingredients the rows hold, when the sheet is opened from the plan. */
    val meals: List<String> = emptyList(),
    /** The planned meals left out because they have no recipe. */
    val withoutRecipe: List<String> = emptyList(),
    /** The planned meals left out because their recipe is not on the device. */
    val recipeMissing: List<String> = emptyList(),
    /** The chosen lists the account may write, for the chooser. */
    val lists: List<LocalTaskList> = emptyList(),
    /** The list the ingredients go to, or `null` when there is none to write. */
    val list: LocalTaskList? = null,
    val rows: List<RecipeRow> = emptyList(),
    /** The names of the selected rows. */
    val selected: Set<String> = emptySet(),
    /** The open item of [list] for each row name that is already on it. */
    val onList: Map<String, ShoppingItem> = emptyMap(),
    /** The result of the last add, until its message was shown. */
    val added: Added? = null,
) {
    /** Whether adding is possible: a list to write and at least one selected row. */
    val canAdd: Boolean get() = list != null && rows.any { it.name in selected }
}

/**
 * The sheet that puts a recipe's ingredients on a shopping list (design D5 of recipe-shopping). It lists the rows
 * for the servings the recipe view shows, preselects all but the pantry staples, presets the list opened last, and
 * adds through [ItemAdder], also without network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeShoppingViewModel(
    tasks: TaskRepository,
    taskLists: TaskListRepository,
    private val preferences: ShoppingPreferences,
    private val sync: SyncControl,
    private val catalogs: ShoppingCatalogs,
    locale: Locale,
) : ViewModel() {
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    private val adder = ItemAdder(tasks, catalogs, CatalogLanguage.of(locale), collator)
    private val sheet = MutableStateFlow(Sheet())

    private val writable: Flow<List<LocalTaskList>> = taskLists.lists()
        .map { lists -> lists.filter { it.writable && it.state == TaskListState.ACTIVE } }

    private val list: Flow<LocalTaskList?> =
        combine(writable, preferences.lastListId, sheet.map { it.chosen }) { lists, last, chosen ->
            lists.firstOrNull { it.localId == chosen } ?: lists.firstOrNull { it.localId == last }
                ?: lists.firstOrNull()
        }

    private val openItems: Flow<List<ShoppingItem>> = list.flatMapLatest { shown ->
        shown?.let { tasks.items(it.localId) }?.map { items -> items.filterNot { it.completed } } ?: flowOf(emptyList())
    }

    /** The state of the sheet. */
    val state: StateFlow<RecipeShoppingUiState> =
        combine(sheet, writable, list, openItems) { current, lists, shown, open ->
            RecipeShoppingUiState(
                open = current.open,
                servings = current.servings,
                meals = current.meals,
                withoutRecipe = current.withoutRecipe,
                recipeMissing = current.recipeMissing,
                lists = lists,
                list = shown,
                rows = current.rows,
                selected = current.selected,
                onList = current.rows.mapNotNull { row ->
                    open.firstOrNull { collator.equals(it.summary, row.name) }?.let { row.name to it }
                }.toMap(),
                added = current.added,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), RecipeShoppingUiState())

    /** Opens the sheet for the ingredient [lines] at [factor], which the view shows for [servings]. */
    fun open(lines: List<String>, factor: Rational, servings: Int?) =
        open(listOf(ShoppingPart(lines, factor)), Sheet(servings = servings))

    /**
     * Opens the sheet for the planned meals of [parts], naming them and the meals left out [withoutRecipe] or
     * because their recipe is missing ([recipeMissing]) (spec recipe-shopping, "Rows for planned meals").
     */
    fun openMeals(parts: List<ShoppingPart>, withoutRecipe: List<String>, recipeMissing: List<String>) = open(
        parts,
        Sheet(meals = parts.mapNotNull { it.meal }, withoutRecipe = withoutRecipe, recipeMissing = recipeMissing),
    )

    private fun open(parts: List<ShoppingPart>, header: Sheet) {
        viewModelScope.launch {
            val rows = recipeRows(parts, catalogs.marks(), collator)
            val selected = rows.filterNot { it.staple }.map { it.name }.toSet()
            sheet.update { current ->
                header.copy(open = true, rows = rows, selected = selected, added = current.added)
            }
        }
    }

    /** Chooses the list with [listId] to add to. */
    fun choose(listId: Long) {
        sheet.update { it.copy(chosen = listId) }
    }

    /** Selects the row [name], or deselects it when it is selected. */
    fun toggle(name: String) {
        sheet.update { current ->
            val selected = if (name in current.selected) current.selected - name else current.selected + name
            current.copy(selected = selected)
        }
    }

    /** Closes the sheet without adding. */
    fun dismiss() {
        sheet.update { it.copy(open = false) }
    }

    /**
     * Puts the selected rows on the chosen list, makes it the list opened last, closes the sheet and lets the sync
     * know (spec "Ingredients already on the list", "Ingredients new to the list", "After adding").
     */
    fun add() {
        val current = state.value
        val target = current.list ?: return
        val entries = current.rows.filter { it.name in current.selected }.map { it.ingredient }
        if (entries.isEmpty()) return
        sheet.update { it.copy(open = false) }
        viewModelScope.launch {
            preferences.setLastListId(target.localId)
            val count = adder.addAll(target.localId, entries)
            sync.afterLocalChange()
            sheet.update { it.copy(added = Added(count, target)) }
        }
    }

    /** Tells that the message after adding was shown. */
    fun messageShown() {
        sheet.update { it.copy(added = null) }
    }

    private data class Sheet(
        val open: Boolean = false,
        val servings: Int? = null,
        val meals: List<String> = emptyList(),
        val withoutRecipe: List<String> = emptyList(),
        val recipeMissing: List<String> = emptyList(),
        val rows: List<RecipeRow> = emptyList(),
        val selected: Set<String> = emptySet(),
        val chosen: Long? = null,
        val added: Added? = null,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
