package io.github.tycho991.kombu.shoppingcatalog

import java.text.Collator

/**
 * An item the household bought before, from the purchase history of the list (design D6 of thumb-reach-layout).
 */
public data class PastItem(
    /** The item's name as it should be shown. */
    public val name: String,
    /** How likely the household buys it again; larger is more likely. */
    public val weight: Double,
    /** When it was last ticked off, in epoch milliseconds. */
    public val lastBoughtAt: Long,
)

/**
 * Ranks the suggestions for the input field of the shopping list (design D4 of shopping-suggestions, design D6 of
 * thumb-reach-layout).
 */
public object Suggestions {
    /** How many suggestions the input field shows at most. */
    public const val LIMIT: Int = 8

    /**
     * The names to suggest for the typed name [query]:
     * - with an empty query, the [history] alone, the most likely first (spec "Most likely items");
     * - otherwise the names whose start, or the start of one of their words, equals the query, ignoring case: first
     *   from the [history], the most likely first, then from the [catalog], alphabetically (spec "Matching
     *   suggestions").
     *
     * The history is ordered by [PastItem.weight], then by [PastItem.lastBoughtAt], both descending.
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
            .sortedWith(compareByDescending<PastItem> { it.weight }.thenByDescending { it.lastBoughtAt })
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
