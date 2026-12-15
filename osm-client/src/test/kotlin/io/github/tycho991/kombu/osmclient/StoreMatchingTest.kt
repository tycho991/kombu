package io.github.tycho991.kombu.osmclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Task 1.1 of store-detection: spec "Matching a position to a store". */
class StoreMatchingTest {
    private val here = GeoPoint(52.0, 13.0)

    private fun store(number: Long, metersNorth: Double, radius: Int) = Place(
        StoreId(ElementType.WAY, number),
        // About 111 195 m per degree of latitude.
        GeoPoint(here.latitude + metersNorth / 111_195.0, here.longitude),
        radius,
    )

    @Test
    fun `a store within its radius plus the accuracy`() {
        val linked = store(1, 30.0, 60)

        assertEquals(linked, matchStore(here, 20.0, listOf(linked)))
    }

    @Test
    fun `accuracy counts at most fifty meters`() {
        val near = store(1, 105.0, 60)

        assertEquals(near, matchStore(here, 50.0, listOf(near)))
        assertEquals(near, matchStore(here, 90.0, listOf(near)))
        assertNull(matchStore(here, 40.0, listOf(near)))
    }

    @Test
    fun `a position less accurate than 100 m matches nothing`() {
        val store = store(1, 0.0, 60)

        assertEquals(store, matchStore(here, 100.0, listOf(store)))
        assertNull(matchStore(here, 150.0, listOf(store)))
        assertNull(matchStore(here, Double.NaN, listOf(store)))
    }

    @Test
    fun `the nearest center wins`() {
        val far = store(1, 45.0, 60)
        val close = store(2, 20.0, 60)

        assertEquals(close, matchStore(here, 10.0, listOf(far, close)))
    }

    @Test
    fun `of equally near stores the first`() {
        val first = store(1, 20.0, 60)
        val second = store(2, 20.0, 60)

        assertEquals(first, matchStore(here, 10.0, listOf(first, second)))
    }

    @Test
    fun `no stores, no match`() {
        assertNull(matchStore(here, 10.0, emptyList<Place>()))
    }

    @Test
    fun `a negative accuracy counts as none`() {
        val store = store(1, 65.0, 60)

        assertNull(matchStore(here, -20.0, listOf(store)))
    }

    private data class Place(override val id: StoreId, override val center: GeoPoint, override val radiusMeters: Int) :
        StorePlace
}
