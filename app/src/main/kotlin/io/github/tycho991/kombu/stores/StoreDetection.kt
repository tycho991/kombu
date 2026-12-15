package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.StoreLinkRepository
import io.github.tycho991.kombu.data.tasks.StorePreferences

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
)
