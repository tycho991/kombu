package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.osmclient.GridCell
import io.github.tycho991.kombu.osmclient.ShopCandidate

/** Blocks kept in memory, per server, for tests; it counts what was asked of it. */
class FakeShopBlockStore : ShopBlockStore {
    /** The kept blocks by server and cell. */
    val blocks = mutableMapOf<Pair<String, GridCell>, List<ShopCandidate>>()

    /** How often everything was deleted. */
    var deletions = 0

    override suspend fun read(endpoint: String, cell: GridCell): List<ShopCandidate>? = blocks[endpoint to cell]

    override suspend fun write(endpoint: String, cell: GridCell, shops: List<ShopCandidate>, still: () -> Boolean) {
        if (!still()) return
        blocks.keys.removeAll { it.first != endpoint }
        blocks[endpoint to cell] = shops
    }

    override suspend fun delete() {
        blocks.clear()
        deletions++
    }
}
