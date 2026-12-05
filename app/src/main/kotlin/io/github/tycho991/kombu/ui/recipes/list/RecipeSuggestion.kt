package io.github.tycho991.kombu.ui.recipes.list

import io.github.tycho991.kombu.data.recipes.searchForm
import java.text.Collator
import java.util.Locale

/** A recipe the search field suggests (spec "Recipe suggestions"). */
data class RecipeSuggestion(val localId: Long, val name: String)

/** How many recipes the search field suggests at most. */
const val RECIPE_SUGGESTION_LIMIT: Int = 8

/** Anything but letters and digits separates words, as in the shopping catalog: `Curry (vegan)` has `vegan`. */
private val WORD_SEPARATOR = Regex("""[^\p{L}\p{N}]+""")

/**
 * The recipes to suggest for the typed [query] (spec "Recipe suggestions", design D6 of thumb-reach-layout):
 * - with an empty query, the [recipes] with a weight above 0;
 * - otherwise the recipes whose name, or a word of it, starts with the query, ignoring case and accents.
 *
 * They are ordered by their weight in [weights], the largest first, then by name in the order of [locale]. At most
 * [limit] recipes are returned.
 */
fun recipeSuggestions(
    query: String,
    recipes: List<RecipeSuggestion>,
    weights: Map<Long, Double>,
    locale: Locale,
    limit: Int = RECIPE_SUGGESTION_LIMIT,
): List<RecipeSuggestion> {
    val wanted = searchForm(query.trim())
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    fun weight(recipe: RecipeSuggestion) = weights[recipe.localId] ?: 0.0
    return recipes
        .filter { if (wanted.isEmpty()) weight(it) > 0 else matches(it.name, wanted) }
        .sortedWith(compareByDescending(::weight).thenBy(collator) { it.name })
        .take(limit)
}

private fun matches(name: String, wanted: String): Boolean {
    val form = searchForm(name.trim())
    return form.startsWith(wanted) || form.split(WORD_SEPARATOR).any { it.startsWith(wanted) }
}
