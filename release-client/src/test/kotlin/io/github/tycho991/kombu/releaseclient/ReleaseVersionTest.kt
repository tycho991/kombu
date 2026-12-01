package io.github.tycho991.kombu.releaseclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Task 3.1 of app-updates: the version form, its order and its codes, the same examples as the build logic. */
class ReleaseVersionTest {
    @Test
    fun `stable and dev tags parse`() {
        assertEquals(ReleaseVersion(1, 2, 3), ReleaseVersion.parse("v1.2.3"))
        assertEquals(ReleaseVersion(1, 2, 3), ReleaseVersion.parse("1.2.3"))
        assertEquals(ReleaseVersion(0, 2, 0, 3), ReleaseVersion.parse("v0.2.0-dev.3"))
        assertEquals(ReleaseVersion(10, 0, 99, 98), ReleaseVersion.parse("10.0.99-dev.98"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "v", "1.2", "1.2.3.4", "1.100.0", "1.2.100", "01.2.3", "1.02.3", "1.2.3-dev", "1.2.3-dev.0",
            "1.2.3-dev.99", "1.2.3-dev.01", "1.2.3-beta.1", "V1.2.3", " 1.2.3", "99999999999.0.0",
        ],
    )
    fun `anything else does not parse`(text: String) {
        assertNull(ReleaseVersion.parse(text))
    }

    @Test
    fun `dev versions come before their stable version`() {
        val ordered = listOf("0.1.0", "0.2.0-dev.1", "0.2.0-dev.2", "0.2.0", "0.2.1-dev.1", "0.2.1", "1.0.0")
            .map { ReleaseVersion.parse(it)!! }

        assertEquals(ordered, ordered.shuffled(kotlin.random.Random(1)).sorted())
    }

    @Test
    fun `codes match the build logic`() {
        assertEquals(10_099L, ReleaseVersion.parse("0.1.0")!!.code)
        assertEquals(20_003L, ReleaseVersion.parse("0.2.0-dev.3")!!.code)
        assertEquals(20_099L, ReleaseVersion.parse("0.2.0")!!.code)
        assertEquals(1_020_399L, ReleaseVersion.parse("1.2.3")!!.code)
        assertEquals(1_030_099L, ReleaseVersion.parse("1.3.0")!!.code)
    }

    @Test
    fun `stable or dev`() {
        assertTrue(ReleaseVersion(1, 0, 0).isStable)
        assertFalse(ReleaseVersion(1, 0, 0, 1).isStable)
    }

    @Test
    fun `the text is the tag without v`() {
        assertEquals("1.2.3", ReleaseVersion(1, 2, 3).toString())
        assertEquals("0.2.0-dev.3", ReleaseVersion(0, 2, 0, 3).toString())
    }

    @Test
    fun `out-of-range parts are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { ReleaseVersion(-1, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseVersion(0, 100, 0) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseVersion(0, 0, 100) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseVersion(0, 1, 0, 99) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseVersion(0, 1, 0, 0) }
    }
}
