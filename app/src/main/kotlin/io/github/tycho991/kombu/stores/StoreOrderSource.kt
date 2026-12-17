package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.StoreOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The store [name] whose learned [order] sorts a shopping list (spec store-order "Sorting the list in a store"). */
data class SortingStore(val name: String, val order: StoreOrder)

/** What the shopping list needs of the visit (design D4 of store-order). */
interface StoreOrderSource {
    /** The store of the visit, which a tick records; `null` without one or with store detection off. */
    suspend fun currentStore(): StoreMark?

    /** Reports that an item with [category] was ticked off in the list [listId], to learn the store's order. */
    suspend fun ticked(listId: Long, category: String)

    /** The store whose learned order sorts the list [listId] now, or `null` while the usual order holds. */
    fun sorting(listId: Long): Flow<SortingStore?>

    /** No store detection: no store, no learning and the usual order. */
    companion object None : StoreOrderSource {
        override suspend fun currentStore(): StoreMark? = null

        override suspend fun ticked(listId: Long, category: String) = Unit

        override fun sorting(listId: Long): Flow<SortingStore?> = flowOf(null)
    }
}
