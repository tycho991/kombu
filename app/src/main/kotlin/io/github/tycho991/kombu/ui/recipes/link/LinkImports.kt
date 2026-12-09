package io.github.tycho991.kombu.ui.recipes.link

import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What the link import needs from outside the app's screens (designs D3–D5 of recipe-from-link). */
interface LinkImports {
    /** How long the import through Cookbook waits for the sync to bring the stored recipe. */
    val recipeWait: Duration get() = 60.seconds

    /** Whether the device has a network with internet access right now. */
    fun isOnline(): Boolean

    /** Loads the recipe page at [url] with the limits of the page download. */
    suspend fun load(url: String): PageResult

    /** Asks the signed-in account's Cookbook to import [url] on the server. */
    suspend fun importWithCookbook(url: String): NextcloudResult<ImportOutcome>
}
