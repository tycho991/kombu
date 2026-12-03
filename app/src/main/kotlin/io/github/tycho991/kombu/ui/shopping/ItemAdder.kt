package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskEdit
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.ingredientparser.ShoppingIngredient
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import kotlinx.coroutines.flow.first
import java.text.Collator

/**
 * Puts items on a shopping list by the rules typing a name and adding a recipe share (design D3 of recipe-shopping):
 * a name among the done items of the list opens the one ticked off last again (design D5 of shopping-suggestions),
 * and any other name becomes a new item with the category of the household's lists or of the catalog of [language]
 * (design D6). Names are compared with [collator]. The caller lets the sync know about the change.
 */
internal class ItemAdder(
    private val tasks: TaskRepository,
    private val catalogs: ShoppingCatalogs,
    private val language: CatalogLanguage,
    private val collator: Collator,
) {
    /**
     * Puts [name] with [quantity] on the list [listId], which must not hold it open; [bought] are the done items of
     * that list, the latest ticked off first. The items of every list are read only when a category must be found.
     * Returns the result of storing it, so that the caller can point out a refusal (design D2 of atomic-item-edits).
     */
    suspend fun add(listId: Long, name: String, quantity: ShoppingQuantity?, bought: List<ShoppingItem>): EditResult =
        put(listId, name, quantity, bought.firstOrNull { same(it, name) }) { tasks.items(null).first() }

    /**
     * Puts every one of [entries] on the list [listId] (spec recipe-shopping, "Ingredients already on the list",
     * "Ingredients new to the list"): an entry open on the list gives that item the sum of both quantities when both
     * have one and they add up, and leaves it unchanged otherwise; every other entry is put on the list as by [add].
     * The entries must have different names. Returns how many entries went to the list: an entry the store refused,
     * as on a list that became read-only or left the account, does not count.
     */
    suspend fun addAll(listId: Long, entries: List<ShoppingIngredient>): Int {
        val everyList = tasks.items(null).first()
        return entries.count { entry ->
            val open = everyList.firstOrNull { it.listId == listId && !it.completed && same(it, entry.name) }
            val result = if (open == null) {
                put(listId, entry.name, entry.quantity, latestDone(everyList, listId, entry.name)) { everyList }
            } else {
                val have = open.quantity?.let(ShoppingQuantity::parse)
                val sum = entry.quantity?.let { adding -> have?.plus(adding) }
                if (sum != null) tasks.change(open.localId, TaskEdit.SetQuantity(sum.toStored())) else null
            }
            // An open item left as it is was on the list already.
            result == null || result is EditResult.Done
        }
    }

    private suspend fun put(
        listId: Long,
        name: String,
        quantity: ShoppingQuantity?,
        earlier: ShoppingItem?,
        everyList: suspend () -> List<ShoppingItem>,
    ): EditResult {
        val stored = quantity?.toStored()
        val category = earlier?.category
            ?: newItemCategory(name, listId, everyList(), catalogs.catalog(language), collator)
        return if (earlier != null) {
            tasks.change(earlier.localId, TaskEdit.Reuse(stored, category.takeIf { earlier.category == null }))
        } else {
            tasks.create(listId, name, listOfNotNull(category), stored)
        }
    }

    /** The done item [name] on the list [listId] that was ticked off last, or `null`. */
    private fun latestDone(everyList: List<ShoppingItem>, listId: Long, name: String): ShoppingItem? = everyList
        .filter { it.listId == listId && it.completed && same(it, name) }
        .sortedWith(compareBy(nullsLast(reverseOrder())) { it.completedAt })
        .firstOrNull()

    private fun same(item: ShoppingItem, name: String): Boolean = collator.equals(item.summary, name)
}
