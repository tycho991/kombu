package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.GridCell
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** How long the shops of a block are kept, in milliseconds (spec "Limits of the lookup"). */
internal const val STORED_BLOCK_MILLIS = 30L * 24 * 60 * 60 * 1000

/** How many blocks are kept on the device. */
internal const val STORED_BLOCKS = 200

/**
 * The shops of blocks loaded before, kept on the device per server (design D11 of store-detection, spec "No
 * positions are kept"). A store never throws: what it cannot read counts as missing.
 */
interface ShopBlockStore {
    /** The shops of [cell]'s block as [endpoint] gave them in the last 30 days, or `null`. */
    suspend fun read(endpoint: String, cell: GridCell): List<ShopCandidate>?

    /**
     * Keeps [shops] as the block of [cell] from [endpoint] when [still] holds at the time of writing, checked in turn
     * with [delete]; blocks of another server are dropped.
     */
    suspend fun write(endpoint: String, cell: GridCell, shops: List<ShopCandidate>, still: () -> Boolean = { true })

    /** Deletes every kept block. */
    suspend fun delete()
}

/**
 * [ShopBlockStore] in one JSON [file], read once and written whole through a temporary file. [now] is the wall
 * clock, since blocks outlive a restart of the device.
 */
class FileShopBlockStore(private val file: File, private val now: () -> Long = System::currentTimeMillis) :
    ShopBlockStore {
    private val mutex = Mutex()
    private var loaded: StoredBlocks? = null

    override suspend fun read(endpoint: String, cell: GridCell): List<ShopCandidate>? = mutex.withLock {
        load().takeIf { it.endpoint == endpoint }
            ?.blocks
            ?.firstOrNull { it.row == cell.row && it.column == cell.column && fresh(it) }
            ?.shops
            ?.mapNotNull(StoredShop::toShop)
    }

    override suspend fun write(
        endpoint: String,
        cell: GridCell,
        shops: List<ShopCandidate>,
        still: () -> Boolean,
    ): Unit = mutex.withLock {
        if (!still()) return@withLock
        val kept = load().takeIf { it.endpoint == endpoint }?.blocks.orEmpty()
            .filter { fresh(it) && !(it.row == cell.row && it.column == cell.column) }
        val block = StoredBlock(cell.row, cell.column, now(), shops.map(StoredShop::of))
        val next = StoredBlocks(endpoint, (kept + block).sortedBy { it.loadedAt }.takeLast(STORED_BLOCKS))
        loaded = next
        withContext(Dispatchers.IO) {
            try {
                file.parentFile?.mkdirs()
                val temporary = File(file.path + ".tmp")
                temporary.writeText(format.encodeToString(StoredBlocks.serializer(), next))
                if (!temporary.renameTo(file)) temporary.delete()
            } catch (_: IOException) {
                // A block that is not kept is asked for again; detection goes on without it.
            }
        }
    }

    override suspend fun delete() = mutex.withLock {
        loaded = StoredBlocks()
        withContext(Dispatchers.IO) {
            file.delete()
            File(file.path + ".tmp").delete()
        }
        Unit
    }

    private fun fresh(block: StoredBlock): Boolean = now() - block.loadedAt in 0 until STORED_BLOCK_MILLIS

    private suspend fun load(): StoredBlocks = loaded ?: withContext(Dispatchers.IO) {
        try {
            if (file.exists()) format.decodeFromString(StoredBlocks.serializer(), file.readText()) else StoredBlocks()
        } catch (_: IOException) {
            StoredBlocks()
        } catch (_: SerializationException) {
            StoredBlocks()
        } catch (_: IllegalArgumentException) {
            StoredBlocks()
        }
    }.also { loaded = it }

    private companion object {
        val format = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class StoredBlocks(val endpoint: String = "", val blocks: List<StoredBlock> = emptyList())

@Serializable
private data class StoredBlock(val row: Int, val column: Int, val loadedAt: Long, val shops: List<StoredShop>)

@Serializable
private data class StoredShop(
    val id: String,
    val name: String,
    val address: String? = null,
    val latitude: Double,
    val longitude: Double,
    val radius: Int,
) {
    fun toShop(): ShopCandidate? = StoreId.parse(id)?.let {
        ShopCandidate(it, name, address, GeoPoint(latitude, longitude), radius)
    }

    companion object {
        fun of(shop: ShopCandidate) = StoredShop(
            shop.id.toString(),
            shop.name,
            shop.address,
            shop.center.latitude,
            shop.center.longitude,
            shop.radiusMeters,
        )
    }
}
