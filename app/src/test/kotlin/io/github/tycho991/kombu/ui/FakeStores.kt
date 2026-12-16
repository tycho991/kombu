package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.osmclient.Bounds
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.stores.Fix
import io.github.tycho991.kombu.stores.LocationSource
import io.github.tycho991.kombu.stores.ShopSource

/** The position of the pretend phone: precise, nowhere until a test sets [fix]; counts its reads. */
class FakeLocationSource : LocationSource {
    @Volatile override var precise: Boolean = true

    @Volatile var fix: Fix? = null

    @Volatile var reads: Int = 0

    override suspend fun current(): Fix? {
        reads++
        return fix
    }
}

/** A pretend Overpass server that answers [result], after [gate] when one is set, and records what it was asked. */
class FakeShopSource : ShopSource {
    @Volatile var result: OverpassResult = OverpassResult.Shops(emptyList())

    @Volatile var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val asked: MutableList<Bounds> = java.util.Collections.synchronizedList(mutableListOf())

    override suspend fun shops(endpoint: String, bounds: Bounds): OverpassResult {
        asked += bounds
        gate?.await()
        return result
    }
}
