package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * The starter catalogs, each loaded once and off the main thread (design D8 of shopping-suggestions). One instance
 * lives in the app container, so every screen shares the loaded catalogs.
 */
class ShoppingCatalogs(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val catalogs = ConcurrentHashMap<CatalogLanguage, ShoppingCatalog>()

    @Volatile
    private var order: GroupOrder? = null

    /** The catalog of [language]. */
    suspend fun catalog(language: CatalogLanguage): ShoppingCatalog = catalogs[language] ?: withContext(dispatcher) {
        catalogs.getOrPut(language) { ShoppingCatalog.load(language) }
    }

    /** The group order over the catalogs of every language. */
    suspend fun order(): GroupOrder =
        order ?: GroupOrder(CatalogLanguage.entries.map { catalog(it) }).also { order = it }
}
