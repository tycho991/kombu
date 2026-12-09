package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import io.github.tycho991.kombu.ui.recipes.link.LinkImports
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [LinkImports] for tests: the device is [online], pages answer with [page] (by default a page without a recipe),
 * and Cookbook answers with [cookbook]. A test that needs a slow page sets [pageAnswer] and completes it later.
 */
class FakeLinkImports : LinkImports {
    override var recipeWait: Duration = 5.seconds
    var online = true
    var page: PageResult = PageResult.Page("<html></html>", "https://example.org/")
    var pageAnswer: CompletableDeferred<PageResult>? = null
    var cookbook: NextcloudResult<ImportOutcome> = NextcloudResult.Success(ImportOutcome.Refused(null))
    val loaded: MutableList<String> = CopyOnWriteArrayList()
    val imported: MutableList<String> = CopyOnWriteArrayList()

    override fun isOnline(): Boolean = online

    override suspend fun load(url: String): PageResult {
        loaded += url
        return pageAnswer?.await() ?: page
    }

    override suspend fun importWithCookbook(url: String): NextcloudResult<ImportOutcome> {
        imported += url
        return cookbook
    }
}
