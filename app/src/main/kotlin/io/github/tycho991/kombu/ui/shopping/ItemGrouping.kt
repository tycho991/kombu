package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.StoreOrder
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import java.text.Collator

/** The groups of the open items, and whether a store's learned order sorted them (design D5 of store-order). */
internal data class Grouped(val groups: List<ItemGroup>, val learned: Boolean)

/** Groups the open items of the shopping list by category (design D2 of shopping-list, D7 of shopping-suggestions). */
internal class ItemGrouping(private val collator: Collator) {
    /**
     * The [groups] of [open], with the groups that have a place in the [learned] order of a store first, by their
     * average place, when at least two have one (spec store-order "Sorting the list in a store"). Ties and the other
     * groups keep the usual order.
     */
    fun grouped(open: List<ShoppingItem>, order: GroupOrder?, learned: StoreOrder?): Grouped {
        val usual = groups(open, order)
        val places = learned?.places.orEmpty().entries
            .groupBy({ collator.getCollationKey(it.key) }, { it.value })
            .mapValues { (_, averages) -> averages.min() }
        fun placeOf(group: ItemGroup): Double? = group.category?.let { places[collator.getCollationKey(it)] }
        val placed = usual.filter { placeOf(it) != null }
        if (placed.size < MIN_LEARNED_GROUPS) return Grouped(usual, learned = false)
        val first = placed.sortedBy(::placeOf)
        return Grouped(first + usual.filterNot { it in placed }, learned = true)
    }

    /**
     * The open items by their first category: the catalog's groups first in store [order], then the other
     * categories with the collator, and the items without category last. Within a group, the items are sorted with
     * the collator. Without an [order], all categories are sorted with the collator.
     */
    fun groups(open: List<ShoppingItem>, order: GroupOrder?): List<ItemGroup> {
        val byCategory = open.groupBy { item -> item.category?.let { collator.getCollationKey(it) } }
        return byCategory.entries
            .map { (_, members) -> ItemGroup(label(members), members.sortedWith(compareBy(collator) { it.summary })) }
            .sortedWith(
                compareBy<ItemGroup> { it.category == null }
                    .thenBy { group -> group.category?.let { order?.rank(it) } ?: Int.MAX_VALUE }
                    .thenBy(collator) { it.category.orEmpty() },
            )
    }

    /**
     * The spelling a group shows when its items write the category differently, such as `Kühlregal` and
     * `kühlregal`: the most frequent one, and on a tie the one of the item created first.
     */
    private fun label(members: List<ShoppingItem>): String? = members
        .filter { it.category != null }
        .groupBy { it.category }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String?, List<ShoppingItem>>> { it.value.size }
                .thenBy { entry -> entry.value.minOf { it.localId } },
        )
        .firstOrNull()
        ?.key
}

/** How many groups need a learned place before a store's order sorts the list. */
private const val MIN_LEARNED_GROUPS = 2
