package io.github.tycho991.kombu.shoppingcatalog

import java.text.Collator

/** An item the household bought before: a done item of the list, with the time it was ticked off, if known. */
public data class PastItem(
    /** The item's name as stored. */
    public val name: String,
    /** When the item was ticked off (epoch milliseconds), or `null` when not recorded. */
    public val completedAt: Long?,
)

/** Ranks the suggestions for the input field of the shopping list (design D4 of shopping-suggestions). */
public object Suggestions {
    /** How many suggestions the input field shows at most. */
    public const val LIMIT: Int = 8

    /**
     * The names to suggest for the typed name [query]:
     * - with an empty query, the [history] alone, the latest ticked off first (spec "Recently bought");
     * - otherwise the names whose start, or the start of one of their words, equals the query, ignoring case: first
     *   from the [history], the latest first, then from the [catalog], alphabetically.
     *
     * Names [open] in the list are left out, and each name appears once, ignoring case. A catalog item is left out
     * when one of its spellings is already taken. At most [limit] names are returned.
     */
    public fun rank(
        query: String,
        history: List<PastItem>,
        open: Collection<String>,
        catalog: ShoppingCatalog?,
        limit: Int = LIMIT,
    ): List<String> {
        val wanted = normalized(query)
        val taken = open.mapTo(mutableSetOf(), ::key)
        val result = mutableListOf<String>()
        fun offer(name: String) {
            if (result.size < limit && taken.add(key(name))) result += name
        }
        history
            .sortedWith(compareBy(nullsLast(reverseOrder())) { it.completedAt })
            .filter { wanted.isEmpty() || matches(it.name, wanted) }
            .forEach { offer(it.name) }
        if (wanted.isEmpty() || catalog == null) return result
        val collator = Collator.getInstance(catalog.language.locale)
        catalog.items
            .filter { item -> item.spellings.none { key(it) in taken } }
            .mapNotNull { item -> item.spellings.firstOrNull { matches(it, wanted) } }
            .sortedWith(collator)
            .forEach(::offer)
        return result
    }

    private fun matches(name: String, wanted: String): Boolean =
        normalized(name).startsWith(wanted) || words(name).any { it.startsWith(wanted) }
}
