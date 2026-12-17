package io.github.tycho991.kombu.osmclient

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A position on the earth in degrees: [latitude] from -90 to 90, [longitude] from -180 to 180. */
public data class GeoPoint(val latitude: Double, val longitude: Double) {
    /** The great-circle distance to [other] in meters, by the haversine formula. */
    public fun distanceTo(other: GeoPoint): Double {
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(other.longitude - longitude)
        val h = sin(dLat / 2).let { it * it } + cos(lat1) * cos(lat2) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(h)))
    }

    private companion object {
        const val EARTH_RADIUS_METERS = 6_371_008.8
    }
}
