package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import java.text.Collator

/** Groups the open items of the shopping list by category (design D2 of shopping-list). */
internal class ItemGrouping(private val collator: Collator) {
    /** The open items by their first category, both sorted with the collator; items without category last. */
    fun groups(open: List<ShoppingItem>): List<ItemGroup> {
        val byCategory = open.groupBy { item -> item.category?.let { collator.getCollationKey(it) } }
        return byCategory.entries
            .sortedWith(compareBy(nullsLast()) { it.key })
            .map { (_, members) -> ItemGroup(label(members), members.sortedWith(compareBy(collator) { it.summary })) }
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
