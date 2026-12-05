package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.shoppingcatalog.PastItem
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import io.github.tycho991.kombu.shoppingcatalog.Suggestions
import java.text.Collator

/**
 * The category of an item the user adds as [name] to the list [listId] (design D6 of shopping-suggestions, spec
 * "Categories for new items"): the category an item of the same name has in the open list, else in another chosen
 * list, else the group of the [catalog] of the app language, if it is loaded. Among the items of the same name in
 * [everyList], an open one counts first, then the one ticked off last, then the one created last.
 */
internal fun newItemCategory(
    name: String,
    listId: Long,
    everyList: List<ShoppingItem>,
    catalog: ShoppingCatalog?,
    collator: Collator,
): String? {
    val named = everyList
        .filter { it.category != null && collator.equals(it.summary, name) }
        .sortedWith(
            compareBy<ShoppingItem> { it.listId != listId }
                .thenBy { it.completed }
                .thenByDescending { it.completedAt ?: 0L }
                .thenByDescending { it.localId },
        )
    return named.firstOrNull()?.category ?: catalog?.groupOf(name)?.let(catalog::groupName)
}

/**
 * The suggestions for the typed [name] (design D4 of shopping-suggestions): from the done items [bought] of the open
 * list, without the names of the [open] items, then from the [catalog].
 */
internal fun suggestions(
    name: String,
    bought: List<ShoppingItem>,
    open: List<ShoppingItem>,
    catalog: ShoppingCatalog?,
): List<String> = Suggestions.rank(
    query = name,
    history = bought.map { PastItem(it.summary, 0.0, it.completedAt ?: 0L) },
    open = open.map { it.summary },
    catalog = catalog,
)
