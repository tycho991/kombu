package io.github.tycho991.kombu.osmclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Task 1.1 of store-detection: distances, grid cells and store identities. */
class GridAndIdTest {
    @Test
    fun `distance between two known points`() {
        // One degree of latitude is about 111.2 km.
        val distance = GeoPoint(52.0, 13.0).distanceTo(GeoPoint(53.0, 13.0))
        assertEquals(111_195.0, distance, 10.0)
    }

    @Test
    fun `a point has no distance to itself`() {
        assertEquals(0.0, GeoPoint(52.5, 13.4).distanceTo(GeoPoint(52.5, 13.4)), 0.0)
    }

    @Test
    fun `the cell of a point and its block`() {
        val cell = GridCell.of(GeoPoint(52.5163, 13.3777))

        assertEquals(GridCell(5251, 891), cell)
        assertEquals("52.500,13.350,52.530,13.395", cell.block.toOverpass())
    }

    @Test
    fun `cells at negative coordinates round down`() {
        val cell = GridCell.of(GeoPoint(-33.8688, -151.2093))

        assertEquals(GridCell(-3387, -10081), cell)
        assertEquals("-33.880,-151.230,-33.850,-151.185", cell.block.toOverpass())
    }

    @Test
    fun `a block is cut at the antimeridian and the poles`() {
        assertEquals("89.980,179.970,90.000,180.000", GridCell.of(GeoPoint(89.995, 179.999)).block.toOverpass())
        assertEquals("-90.000,-180.000,-89.980,-179.970", GridCell.of(GeoPoint(-90.0, -180.0)).block.toOverpass())
    }

    @Test
    fun `identities round-trip`() {
        listOf("node/123", "way/456", "relation/789").forEach { text ->
            assertEquals(text, StoreId.parse(text).toString())
        }
        assertEquals(StoreId(ElementType.WAY, 456), StoreId.parse(" way/456 "))
    }

    @Test
    fun `other text is no identity`() {
        listOf("somewhere", "way/", "way/abc", "way/0", "way/-3", "area/1", "way/1/2", "").forEach { text ->
            assertNull(StoreId.parse(text), text)
        }
    }
}
