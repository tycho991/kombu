package io.github.tycho991.kombu.osmclient

import java.util.Locale
import kotlin.math.floor

/**
 * A cell of the grid Kombu asks OpenStreetMap about (design D1 of store-detection): 0.01° of latitude by 0.015° of
 * longitude, about 1.1 by 1 km in Central Europe. A lookup names the bounds of a [block] of cells, never a position.
 *
 * @property row the cell's number counted northward, `floor(latitude / 0.01)`.
 * @property column the cell's number counted eastward, `floor(longitude / 0.015)`.
 */
public data class GridCell(val row: Int, val column: Int) {
    /** The 3 × 3 cells around this one as one bounding box, cut at the poles and at ±180° longitude. */
    public val block: Bounds
        get() = Bounds(
            south = (row - 1) * CELL_LATITUDE,
            west = (column - 1) * CELL_LONGITUDE,
            north = (row + 2) * CELL_LATITUDE,
            east = (column + 2) * CELL_LONGITUDE,
        ).clamped()

    /** Creates cells. */
    public companion object {
        /** The height of a cell in degrees of latitude. */
        public const val CELL_LATITUDE: Double = 0.01

        /** The width of a cell in degrees of longitude. */
        public const val CELL_LONGITUDE: Double = 0.015

        /** The cell that holds [point]. */
        public fun of(point: GeoPoint): GridCell = GridCell(
            row = floor(point.latitude / CELL_LATITUDE).toInt(),
            column = floor(point.longitude / CELL_LONGITUDE).toInt(),
        )
    }
}

/**
 * A bounding box in degrees.
 *
 * @property south the southern edge's latitude.
 * @property west the western edge's longitude.
 * @property north the northern edge's latitude.
 * @property east the eastern edge's longitude.
 */
public data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    /** The box in the order of Overpass QL, `south,west,north,east`, each rounded to three decimals. */
    public fun toOverpass(): String =
        listOf(south, west, north, east).joinToString(",") { "%.3f".format(Locale.ROOT, it) }

    internal fun clamped(): Bounds = Bounds(
        south = south.coerceIn(-MAX_LATITUDE, MAX_LATITUDE),
        west = west.coerceIn(-MAX_LONGITUDE, MAX_LONGITUDE),
        north = north.coerceIn(-MAX_LATITUDE, MAX_LATITUDE),
        east = east.coerceIn(-MAX_LONGITUDE, MAX_LONGITUDE),
    )

    private companion object {
        const val MAX_LATITUDE = 90.0
        const val MAX_LONGITUDE = 180.0
    }
}
