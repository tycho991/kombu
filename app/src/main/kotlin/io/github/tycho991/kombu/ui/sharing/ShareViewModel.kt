package io.github.tycho991.kombu.ui.sharing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.caldavclient.ShareResult
import io.github.tycho991.kombu.caldavclient.Sharee
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.data.sharing.SharingRepository
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the share screen shows (design D3 and D5 of list-sharing). */
data class ShareUiState(
    /** Whether the shares are being read. */
    val loading: Boolean = true,
    /** Whether the shares could not be read, for example without network; then nothing can be searched or shared. */
    val offline: Boolean = false,
    /** Whether the server rejected the credentials when the shares were read; the user must sign in again. */
    val signInAgain: Boolean = false,
    /** The text typed into the search field. */
    val query: String = "",
    /** The users and groups the last search for [query] found. */
    val results: List<Sharee> = emptyList(),
    /** Whether a search for [query] has answered, so that an empty result means nobody was found. */
    val searched: Boolean = false,
    /** Whether the last search failed. */
    val searchFailed: Boolean = false,
    /** The principals a share is being made with. */
    val sharing: Set<String> = emptySet(),
    /** Who the list or calendar is shared with, also from outside Kombu. */
    val shares: List<Share> = emptyList(),
    /** The user or group a share failed with, until the user has seen the message. */
    val failed: Sharee? = null,
) {
    /** The search results without the users and groups the list or calendar is already shared with. */
    val offered: List<Sharee>
        get() = results.filter { result -> shares.none { it.sharee.principal == result.principal } }
}

/**
 * The share screen of the list or calendar of [kind] at [href] (spec sharing, design D3 and D5 of list-sharing). The
 * search starts after [MIN_QUERY] characters and a pause of [searchDelayMillis]; a newer query drops the answer of an
 * older one. Choosing a user or group shares at once; nothing is stored on the device but the shared state.
 */
class ShareViewModel(
    private val href: String,
    private val kind: ShareKind,
    private val sharing: SharingRepository,
    private val searchDelayMillis: Long = SEARCH_DELAY_MILLIS,
) : ViewModel() {
    private val screen = MutableStateFlow(ShareUiState())
    private var search: Job? = null

    /** The state of the screen. */
    val state: StateFlow<ShareUiState> = screen.asStateFlow()

    init {
        load()
    }

    /** Reads the shares again, as after the connection came back. */
    fun retry() {
        screen.update { it.copy(loading = true) }
        load()
    }

    /** Changes the search text to [text] and searches after a pause. */
    fun query(text: String) {
        screen.update { it.copy(query = text, searchFailed = false) }
        search?.cancel()
        val trimmed = text.trim()
        if (trimmed.length < MIN_QUERY) {
            screen.update { it.copy(results = emptyList(), searched = false) }
            return
        }
        search = viewModelScope.launch {
            delay(searchDelayMillis)
            val result = sharing.search(trimmed)
            screen.update { current ->
                when {
                    current.query.trim() != trimmed -> current
                    result is NextcloudResult.Success -> current.copy(results = result.value, searched = true)
                    else -> current.copy(results = emptyList(), searched = false, searchFailed = true)
                }
            }
        }
    }

    /** Shares the list or calendar with [sharee] for editing. */
    fun share(sharee: Sharee) {
        if (sharee.principal in screen.value.sharing) return
        screen.update { it.copy(sharing = it.sharing + sharee.principal, failed = null) }
        viewModelScope.launch {
            val result = sharing.share(href, kind, sharee)
            if (result == NextcloudResult.Success(ShareResult.Shared)) {
                val shares = (sharing.shares(href) as? NextcloudResult.Success)?.value
                screen.update { current ->
                    current.copy(
                        sharing = current.sharing - sharee.principal,
                        shares = shares ?: (current.shares + Share(sharee, writable = true)),
                    )
                }
            } else {
                screen.update { it.copy(sharing = it.sharing - sharee.principal, failed = sharee) }
            }
        }
    }

    /** Hides the message that a share failed. */
    fun dismissFailure() {
        screen.update { it.copy(failed = null) }
    }

    private fun load() {
        viewModelScope.launch {
            val result = sharing.shares(href)
            screen.update {
                when (result) {
                    is NextcloudResult.Success ->
                        it.copy(loading = false, offline = false, signInAgain = false, shares = result.value)

                    is NextcloudResult.Failure -> it.copy(
                        loading = false,
                        offline = true,
                        signInAgain = result.error == NextcloudError.Unauthorized,
                    )
                }
            }
        }
    }

    internal companion object {
        /** The fewest characters that start a search. */
        const val MIN_QUERY = 2

        /** The pause after typing before the search starts. */
        const val SEARCH_DELAY_MILLIS = 300L
    }
}
