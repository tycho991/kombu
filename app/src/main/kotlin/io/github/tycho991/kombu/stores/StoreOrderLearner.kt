package io.github.tycho991.kombu.stores

import java.util.Locale

/**
 * The categories ticked off in the current visit, per list and in memory only (design D4 of store-order): the first
 * tick of a category in a visit gets the number of categories ticked off in that list before it as its place.
 */
class StoreOrderLearner {
    private var visit: Pair<Long, String>? = null
    private val ticked = mutableMapOf<Long, MutableList<String>>()

    /**
     * The place of [category] ticked off in the list [listId] during the visit [visitNumber] of the store [storeId],
     * or `null` when the category was ticked off there before in this visit. A new visit forgets the earlier ticks.
     */
    @Synchronized
    fun place(visitNumber: Long, storeId: String, listId: Long, category: String): Int? {
        val current = visitNumber to storeId
        if (current != visit) {
            visit = current
            ticked.clear()
        }
        val key = category.trim().lowercase(Locale.ROOT)
        val categories = ticked.getOrPut(listId) { mutableListOf() }
        if (key.isEmpty() || key in categories) return null
        categories += key
        return categories.size - 1
    }
}
