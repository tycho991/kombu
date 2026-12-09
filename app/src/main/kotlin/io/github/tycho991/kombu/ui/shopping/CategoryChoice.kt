package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.sameCategory
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import java.text.Collator
import java.util.Locale

/**
 * One symbol of the category grid (design D5 of item-details-redesign): the category [name] it stores when chosen,
 * its [look], and whether it is the [chosen] one.
 */
internal data class CategoryChoice(val name: String, val look: CategoryLook, val chosen: Boolean)

/**
 * The household's own categories among [categories] (spec "Category grid in the item details"): those that name no
 * catalog group in [order], once per spelling that differs only in case, sorted with [collator].
 */
internal fun ownCategories(categories: List<String>, order: GroupOrder?, collator: Collator): List<String> = categories
    .map(String::trim)
    .filter { it.isNotEmpty() && order?.group(it) == null }
    .sortedWith(collator)
    .distinctBy { it.lowercase(Locale.ROOT) }

/**
 * The symbols of the grid for an item with the category [current] (design D5 of item-details-redesign): the catalog
 * groups in store order with their names from [catalog], the app language's, leaving out the [hidden] ones unless
 * [current] names it; then the own categories of [categories] and [current]. While the catalogs load ([catalog] or
 * [order] is `null`), the grid is empty: without them, a group name would look like an own category for a moment.
 */
internal fun categoryChoices(
    current: String?,
    categories: List<String>,
    hidden: Set<CatalogGroup>,
    catalog: ShoppingCatalog?,
    order: GroupOrder?,
    collator: Collator,
): List<CategoryChoice> {
    if (catalog == null || order == null) return emptyList()
    val currentGroup = current?.let { order.group(it) }
    val groups = CatalogGroup.entries
        .filter { it !in hidden || it == currentGroup }
        .map { CategoryChoice(catalog.groupName(it), CategoryLook.Group(it), chosen = it == currentGroup) }
    val own = ownCategories(categories + listOfNotNull(current), order, collator).map { category ->
        CategoryChoice(
            name = category,
            look = categoryLook(category, order),
            chosen = currentGroup == null && current != null && sameCategory(category, current),
        )
    }
    return groups + own
}
