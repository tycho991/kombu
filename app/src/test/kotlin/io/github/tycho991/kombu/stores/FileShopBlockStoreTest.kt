package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.GridCell
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Task 7.3 of store-detection: the shops of loaded blocks kept on the device (design D11). */
class FileShopBlockStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var clock = 1_000_000L
    private val file: File get() = File(folder.root, "stores/shop-blocks.json")
    private val server = "https://overpass-api.de/api/interpreter"
    private val own = "https://overpass.example.org/api/interpreter"
    private val cell = GridCell(5252, 893)
    private val markt = ShopCandidate(
        StoreId(ElementType.WAY, 456),
        "Markt am Platz",
        "Hauptstraße 1",
        GeoPoint(52.5200, 13.4050),
        60,
    )
    private val korn = ShopCandidate(StoreId(ElementType.NODE, 101), "Bäckerei Korn", null, GeoPoint(52.52, 13.4), 40)

    private fun store() = FileShopBlockStore(file) { clock }

    @Test
    fun aBlockSurvivesARestart() = runTest {
        store().write(server, cell, listOf(markt, korn))

        assertEquals(listOf(markt, korn), store().read(server, cell))
        assertNull(store().read(server, GridCell(5252, 894)))
        assertFalse(File(file.path + ".tmp").exists())
    }

    @Test
    fun aBlockOlderThanThirtyDaysIsMissing() = runTest {
        store().write(server, cell, listOf(markt))

        clock += STORED_BLOCK_MILLIS - 1
        assertEquals(listOf(markt), store().read(server, cell))
        clock += 1
        assertNull(store().read(server, cell))

        store().write(server, GridCell(1, 1), emptyList())
        assertFalse(file.readText().contains("Markt am Platz"))
    }

    @Test
    fun anotherServerFindsNothingAndItsFirstAnswerStartsAfresh() = runTest {
        store().write(server, cell, listOf(markt))

        assertNull(store().read(own, cell))

        store().write(own, GridCell(1, 1), listOf(korn))
        assertNull(store().read(server, cell))
        assertEquals(listOf(korn), store().read(own, GridCell(1, 1)))
        assertFalse(file.readText().contains("Markt am Platz"))
    }

    @Test
    fun atMostTwoHundredBlocksAndTheOldestGoFirst() = runTest {
        val store = store()
        repeat(STORED_BLOCKS + 1) { row ->
            clock += 1
            store.write(server, GridCell(row, 0), listOf(markt))
        }

        assertNull(store().read(server, GridCell(0, 0)))
        assertEquals(listOf(markt), store().read(server, GridCell(1, 0)))
        assertEquals(listOf(markt), store().read(server, GridCell(STORED_BLOCKS, 0)))
    }

    @Test
    fun aBlockLoadedAgainReplacesTheOldOne() = runTest {
        store().write(server, cell, listOf(markt))
        store().write(server, cell, listOf(korn))

        assertEquals(listOf(korn), store().read(server, cell))
    }

    @Test
    fun anUnreadableFileCountsAsEmpty() = runTest {
        file.parentFile?.mkdirs()
        file.writeText("{ kaputt")

        assertNull(store().read(server, cell))

        store().write(server, cell, listOf(markt))
        assertEquals(listOf(markt), store().read(server, cell))
    }

    @Test
    fun deletingRemovesTheFile() = runTest {
        val store = store()
        store.write(server, cell, listOf(markt))
        assertTrue(file.exists())

        store.delete()

        assertFalse(file.exists())
        assertNull(store.read(server, cell))
        assertNull(store().read(server, cell))
    }
}
