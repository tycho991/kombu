package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.Purchase
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import io.github.tycho991.kombu.shoppingcatalog.PastItem
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import io.github.tycho991.kombu.shoppingcatalog.Suggestions
import io.github.tycho991.kombu.ui.likelihood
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
 * The unit the slider of [item]'s details starts with (design D4 of item-details-redesign, spec "Unit given in
 * advance"): the unit of its own readable quantity, else that of an item of the same name in [everyList] with a
 * readable quantity, in the order of [newItemCategory]. `null` is a count, also when nothing is known.
 */
internal fun presetUnit(item: ShoppingItem, everyList: List<ShoppingItem>, collator: Collator): ShoppingUnit? {
    val own = item.quantity?.let(ShoppingQuantity::parse)
    val learned = everyList
        .filter { it.localId != item.localId && collator.equals(it.summary, item.summary) }
        .mapNotNull { other -> other.quantity?.let(ShoppingQuantity::parse)?.let { other to it } }
        .sortedWith(
            compareBy<Pair<ShoppingItem, ShoppingQuantity>> { (other, _) -> other.listId != item.listId }
                .thenBy { (other, _) -> other.completed }
                .thenByDescending { (other, _) -> other.completedAt ?: 0L }
                .thenByDescending { (other, _) -> other.localId },
        )
        .firstOrNull()
        ?.second
    return (own ?: learned)?.unit
}

/**
 * The household's past items from the [purchases] of the open list (design D6 of thumb-reach-layout): the purchases
 * grouped by name with [collator], each name in the spelling of its latest purchase, weighted by [likelihood] at
 * [now], with the time of its latest purchase.
 */
internal fun pastItems(purchases: List<Purchase>, now: Long, collator: Collator): List<PastItem> =
    purchases.groupBy { collator.getCollationKey(it.name) }.values.map { same ->
        val latest = same.maxBy { it.boughtAt }
        PastItem(latest.name, likelihood(same.map { it.boughtAt }, now), latest.boughtAt)
    }

/**
 * The suggestions for the typed [name] (specs "Most likely items" and "Matching suggestions"): from the [past] items
 * of the open list [listId], without the names of the [open] items, then from the [catalog]. Each carries the category
 * the item would get, as [newItemCategory] finds it in [everyList].
 */
@Suppress("LongParameterList") // The inputs of the ranking and of the category lookup, passed on as they are.
internal fun suggestions(
    name: String,
    listId: Long,
    past: List<PastItem>,
    open: List<ShoppingItem>,
    everyList: List<ShoppingItem>,
    catalog: ShoppingCatalog?,
    collator: Collator,
): List<ItemSuggestion> = Suggestions.rank(
    query = name,
    history = past,
    open = open.map { it.summary },
    catalog = catalog,
).map { ItemSuggestion(it, newItemCategory(it, listId, everyList, catalog, collator)) }
