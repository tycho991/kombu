package io.github.tycho991.kombu.data.sharing

import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.caldavclient.ShareResult
import io.github.tycho991.kombu.caldavclient.Sharee
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Nextcloud's CalDAV sharing of the signed-in account, as the share screen needs it (spec caldav-sharing). */
interface SharingApi {
    /** The users and groups the collection at [collection] is shared with. */
    suspend fun shares(collection: HttpUrl): NextcloudResult<List<Share>>

    /** The users and groups whose name contains [text], without the account itself. */
    suspend fun search(text: String): NextcloudResult<List<Sharee>>

    /** Shares the collection at [collection] with [sharee] for editing; nothing is sent unless [owned]. */
    suspend fun share(collection: HttpUrl, owned: Boolean, sharee: Sharee): NextcloudResult<ShareResult>
}

/** [SharingApi] through [CalDavClient] for the signed-in account; without one, calls fail as unauthorized. */
class CalDavSharingApi(
    private val client: CalDavClient,
    private val credentials: suspend () -> NextcloudCredentials?,
) : SharingApi {
    override suspend fun shares(collection: HttpUrl): NextcloudResult<List<Share>> =
        signedIn { client.shares(it, collection) }

    override suspend fun search(text: String): NextcloudResult<List<Sharee>> =
        signedIn { client.searchSharees(it, text) }

    override suspend fun share(collection: HttpUrl, owned: Boolean, sharee: Sharee): NextcloudResult<ShareResult> =
        signedIn { client.share(it, collection, owned, sharee) }

    private suspend fun <T> signedIn(call: suspend (NextcloudCredentials) -> NextcloudResult<T>): NextcloudResult<T> =
        credentials()?.let { call(it) } ?: NextcloudResult.Failure(NextcloudError.Unauthorized)
}

/** What is shared: a shopping list, the chore list or the plan calendar; both lists are task lists. */
enum class ShareKind { SHOPPING_LIST, CHORE_LIST, PLAN_CALENDAR }

/**
 * Sharing lists and the plan calendar from Kombu (spec sharing, design D3 to D6 of list-sharing). Shares, search
 * results and sharees are never stored on the device; after a successful share only the stored `sharedByMe` of the
 * list or calendar is set, so that its share symbol shows before the next sync. Credentials the server rejects are
 * recorded in [credentials] as the sync does, so the app offers to sign in again (design D5).
 */
class SharingRepository(
    private val database: KombuDatabase,
    private val api: SharingApi,
    private val credentials: CredentialsState,
) {
    /** Who the list or calendar at [href] is shared with, including shares made outside Kombu; needs the network. */
    suspend fun shares(href: String): NextcloudResult<List<Share>> = checked(api.shares(href.toHttpUrl()))

    /** The users and groups whose name contains [text]; needs the network. */
    suspend fun search(text: String): NextcloudResult<List<Sharee>> = checked(api.search(text))

    /**
     * Shares the list or calendar of [kind] at [href] with [sharee] for editing. A list or calendar stored on the
     * device is shared only when the account owns it; one that is not stored was offered on a choice screen because
     * the server reported it as owned. Only a successful share changes the stored shared state.
     */
    suspend fun share(href: String, kind: ShareKind, sharee: Sharee): NextcloudResult<ShareResult> {
        val owned = when (kind) {
            ShareKind.SHOPPING_LIST, ShareKind.CHORE_LIST -> database.taskListDao().byHref(href)?.owned
            ShareKind.PLAN_CALENDAR -> database.planCalendarDao().byHref(href)?.owned
        } ?: true
        val result = checked(api.share(href.toHttpUrl(), owned, sharee))
        if (result == NextcloudResult.Success(ShareResult.Shared)) {
            when (kind) {
                ShareKind.SHOPPING_LIST, ShareKind.CHORE_LIST -> database.taskListDao().markSharedByMe(href)
                ShareKind.PLAN_CALENDAR -> database.planCalendarDao().markSharedByMe(href)
            }
        }
        return result
    }

    private suspend fun <T> checked(result: NextcloudResult<T>): NextcloudResult<T> = result.also {
        if (it == NextcloudResult.Failure(NextcloudError.Unauthorized)) credentials.rejectCredentials()
    }
}
