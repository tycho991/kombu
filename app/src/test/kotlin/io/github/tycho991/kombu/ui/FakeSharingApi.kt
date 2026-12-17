package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.caldavclient.ShareResult
import io.github.tycho991.kombu.caldavclient.Sharee
import io.github.tycho991.kombu.data.sharing.SharingApi
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import okhttp3.HttpUrl

/**
 * Nextcloud's sharing on a pretend server: its users and groups, the shares of each collection by address, and
 * switches to go offline, fail reading shares or refuse shares. A successful share is passed to [onShared], so
 * that the pretend list and calendar servers can report the collection as shared, as the next discovery would.
 */
class FakeSharingApi(private val onShared: (String) -> Unit = {}) : SharingApi {
    val directory = mutableListOf<Sharee>()
    val shares = mutableMapOf<String, MutableList<Share>>()
    val searches = mutableListOf<String>()
    var online = true
    var refuse = false
    var sharesError: NextcloudError? = null

    /** Adds a user or group to the server and returns it. */
    fun person(login: String, name: String, group: Boolean = false): Sharee =
        Sharee("principals/${if (group) "groups" else "users"}/$login", name, group).also { directory += it }

    override suspend fun shares(collection: HttpUrl): NextcloudResult<List<Share>> = when {
        sharesError != null -> NextcloudResult.Failure(checkNotNull(sharesError))
        online -> NextcloudResult.Success(shares[collection.toString()].orEmpty().toList())
        else -> offline()
    }

    override suspend fun search(text: String): NextcloudResult<List<Sharee>> {
        searches += text
        return if (online) {
            NextcloudResult.Success(
                directory.filter {
                    it.name.orEmpty().contains(text, ignoreCase = true) ||
                        it.principal.substringAfterLast('/').contains(text, ignoreCase = true)
                },
            )
        } else {
            offline()
        }
    }

    override suspend fun share(collection: HttpUrl, owned: Boolean, sharee: Sharee): NextcloudResult<ShareResult> =
        when {
            !owned -> NextcloudResult.Success(ShareResult.NotOwner)

            !online -> offline()

            refuse -> NextcloudResult.Failure(NextcloudError.ServerError(FORBIDDEN))

            else -> {
                shares.getOrPut(collection.toString()) { mutableListOf() } += Share(sharee, writable = true)
                onShared(collection.toString())
                NextcloudResult.Success(ShareResult.Shared)
            }
        }

    private fun <T> offline(): NextcloudResult<T> = NextcloudResult.Failure(NextcloudError.Unreachable)

    private companion object {
        const val FORBIDDEN = 403
    }
}
