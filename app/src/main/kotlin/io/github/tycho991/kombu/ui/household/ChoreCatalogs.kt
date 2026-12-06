package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.chores.ChoreCatalog
import io.github.tycho991.kombu.chores.ChoreLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The chore starter catalogs, each read once from the `chores` module's resources (design D11 of household-chores). */
class ChoreCatalogs {
    private val mutex = Mutex()
    private val loaded = mutableMapOf<ChoreLanguage, ChoreCatalog>()

    /** The catalog in [language]. */
    suspend fun catalog(language: ChoreLanguage): ChoreCatalog = mutex.withLock {
        loaded[language] ?: withContext(Dispatchers.IO) { ChoreCatalog.load(language) }.also { loaded[language] = it }
    }
}
