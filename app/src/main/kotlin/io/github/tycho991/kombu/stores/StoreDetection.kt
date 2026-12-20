package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.StoreLinkRepository
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.StorePreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What the screens need for store detection (spec store-detection) and the store's order (spec store-order). */
class StoreDetection(
    /** The visit and the arrivals. */
    val detector: StoreDetector,
    /** The switch, the server, the agreement and the hint. */
    val preferences: StorePreferences,
    /** The links of stores to shopping lists. */
    val links: StoreLinkRepository,
    /** Whether the precise location is granted. */
    val location: LocationSource,
) : StoreOrderSource {
    private val learner = StoreOrderLearner()

    /**
     * Turns store detection off and deletes the shops kept on the device (spec "No positions are kept"), to the end
     * even when the screen that asked goes away.
     */
    suspend fun turnOff() = withContext(NonCancellable) {
        preferences.setEnabled(false)
        detector.forget()
    }

    /**
     * The store of the visit while store detection is on, as a tick records it; otherwise `null`, also while a lookup
     * may still bring a nearer shop (design D11).
     */
    override suspend fun currentStore(): StoreMark? = detector.visit.value
        .takeUnless { it.pending }
        ?.store
        ?.takeIf { preferences.settings.first().enabled }
        ?.mark

    /**
     * Learns the place of [category] when the store of the visit is linked to the list [listId] and the category is
     * ticked off there for the first time in this visit (spec "Learning the order of a store"). A refused change of
     * the link, such as in a read-only list, is left silent: the tick itself succeeded.
     */
    override suspend fun ticked(listId: Long, category: String) {
        val visit = detector.visit.value
        val id = visit.store?.takeUnless { visit.pending }?.id?.toString() ?: return
        val linked = preferences.settings.first().enabled &&
            links.linkedStores().first().any { it.listId == listId && it.id == id }
        if (!linked) return
        learner.place(visit.number, id, listId, category)?.let { links.learn(listId, id, category, it) }
    }

    /**
     * The store of the visit with its learned order in the list [listId], while detection is on; none while a lookup
     * may still bring a nearer shop, as for ticks (design D11).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun sorting(listId: Long): Flow<SortingStore?> =
        combine(preferences.settings, detector.visit) { settings, visit ->
            visit.store?.takeIf { settings.enabled && !visit.pending }?.let { it.id.toString() to it.name }
        }
            .distinctUntilChanged()
            .flatMapLatest { store ->
                store?.let { (id, name) ->
                    links.order(
                        listId,
                        id,
                    ).map { order -> order?.let { SortingStore(name, it) } }
                }
                    ?: flowOf(null)
            }
}
