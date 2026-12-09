package io.github.tycho991.kombu.ui.brand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The drawables of the icon and the start screen draw [KelpGeometry]'s paths (design D1 of app-icon), and the motif
 * fits every launcher mask (spec app-icon, "Round mask"). Unit tests run in the module directory, so the drawables
 * are read from there.
 */
class KelpGeometryTest {
    private val expected = mapOf(
        "large_frond" to KelpGeometry.LARGE_FROND,
        "small_frond" to KelpGeometry.SMALL_FROND,
        "back_wave" to KelpGeometry.BACK_WAVE,
        "front_wave" to KelpGeometry.FRONT_WAVE,
    )

    private fun paths(drawable: String): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(File("src/main/res/drawable/$drawable.xml"))
        val nodes = document.getElementsByTagName("path")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttributeNS(ANDROID, "name") to it.getAttributeNS(ANDROID, "pathData") }
    }

    /** The points of an absolute path: every pair of numbers after M, L or C. */
    private fun points(path: String): List<Pair<Float, Float>> = Regex("[MLC]([^MLCVHZ]+)").findAll(path)
        .flatMap { match -> match.groupValues[1].trim().split(Regex("[ ,]+")).map(String::toFloat).chunked(2) }
        .map { (x, y) -> x to y }
        .toList()

    @Test
    fun theLauncherIconDrawsTheGeometry() {
        assertEquals(expected, paths("ic_launcher_foreground"))
    }

    @Test
    fun theThemedIconDrawsTheGeometry() {
        assertEquals(expected, paths("ic_launcher_monochrome"))
    }

    @Test
    fun theStartScreenDrawsTheGeometry() {
        assertEquals(expected, paths("splash_icon_animated") - "bubble_dot")
    }

    @Test
    fun theFrondsLieInsideTheSafeZone() {
        listOf(KelpGeometry.LARGE_FROND, KelpGeometry.SMALL_FROND).flatMap(::points).forEach { (x, y) ->
            assertTrue("($x, $y) outside the safe zone", x in SAFE_ZONE && y in SAFE_ZONE)
        }
    }

    @Test
    fun theWavesRunAcrossTheWholeIcon() {
        listOf(KelpGeometry.BACK_WAVE, KelpGeometry.FRONT_WAVE).forEach { wave ->
            val xs = points(wave).map { it.first }
            val margin = KelpGeometry.WAVE_PERIOD / 2
            assertTrue(xs.min() <= -margin && xs.max() >= KelpGeometry.GRID + margin)
            assertTrue(wave.contains("V${KelpGeometry.GRID.toInt()} "))
        }
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"

        /** The 66 × 66 middle of the 108 grid that every launcher mask shows. */
        val SAFE_ZONE = 21f..87f
    }
}
