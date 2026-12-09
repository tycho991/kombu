package io.github.tycho991.kombu

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.tycho991.kombu.cookbookclient.CookbookClient
import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.data.account.AccountService
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import io.github.tycho991.kombu.recipeimport.RecipePageClient
import io.github.tycho991.kombu.ui.recipes.link.LinkImports
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

/**
 * [LinkImports] on the device (designs D3–D5 of recipe-from-link): pages load through a [RecipePageClient] built from
 * the app's [httpClient], the network state comes from the [ConnectivityManager], and the import through Cookbook uses
 * the signed-in account of [accounts].
 */
class AndroidLinkImports(context: Context, httpClient: OkHttpClient, private val accounts: AccountService) :
    LinkImports {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val pages = RecipePageClient(httpClient, BuildConfig.VERSION_NAME)
    private val cookbook = CookbookClient(httpClient)

    override fun isOnline(): Boolean = connectivity
        ?.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    override suspend fun load(url: String): PageResult = pages.load(url)

    override suspend fun importWithCookbook(url: String): NextcloudResult<ImportOutcome> {
        val credentials = accounts.account.first() ?: return NextcloudResult.Failure(NextcloudError.Unauthorized)
        return cookbook.importRecipe(credentials, url)
    }
}
