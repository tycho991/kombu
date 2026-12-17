package io.github.tycho991.kombu.osmclient

/** A store as far as matching needs it: where its [center] is and how far from it the store reaches. */
public interface StorePlace {
    /** The store's identity. */
    public val id: StoreId

    /** The store's center. */
    public val center: GeoPoint

    /** How far the store reaches from its center, in meters. */
    public val radiusMeters: Int
}

/** The most a position's accuracy counts when matching, in meters (spec "Matching a position to a store"). */
public const val MAX_COUNTED_ACCURACY_METERS: Double = 50.0

/** Positions less accurate than this, in meters, match no store. */
public const val MAX_USABLE_ACCURACY_METERS: Double = 100.0

/**
 * The store [position] is in, or `null` (spec "Matching a position to a store"): a store matches when the distance
 * to its center is at most its radius plus [accuracyMeters], which counts at most [MAX_COUNTED_ACCURACY_METERS]; a
 * position less accurate than [MAX_USABLE_ACCURACY_METERS] matches none; of several, the nearest center wins, and
 * of equally near ones the first.
 */
public fun <T : StorePlace> matchStore(position: GeoPoint, accuracyMeters: Double, stores: List<T>): T? {
    if (accuracyMeters.isNaN() || accuracyMeters > MAX_USABLE_ACCURACY_METERS) return null
    val counted = accuracyMeters.coerceIn(0.0, MAX_COUNTED_ACCURACY_METERS)
    return stores
        .map { it to position.distanceTo(it.center) }
        .filter { (store, distance) -> distance <= store.radiusMeters + counted }
        .minByOrNull { (_, distance) -> distance }
        ?.first
}
