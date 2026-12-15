package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.StoreLinkRepository
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.StorePreferences
import kotlinx.coroutines.flow.first

/** What the screens need for store detection (spec store-detection). */
class StoreDetection(
    /** The visit and the arrivals. */
    val detector: StoreDetector,
    /** The switch, the server, the agreement and the hint. */
    val preferences: StorePreferences,
    /** The links of stores to shopping lists. */
    val links: StoreLinkRepository,
    /** Whether the precise location is granted. */
    val location: LocationSource,
) {
    /** The store of the visit while store detection is on, as a tick records it; otherwise `null`. */
    suspend fun currentStore(): StoreMark? =
        detector.visit.value.store?.takeIf { preferences.settings.first().enabled }?.mark
}
