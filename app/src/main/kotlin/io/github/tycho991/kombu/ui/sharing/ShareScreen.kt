package io.github.tycho991.kombu.ui.sharing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.caldavclient.Sharee
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.joined
import io.github.tycho991.kombu.ui.shopping.Notice

/** The share screen with its view model (spec sharing, design D3 of list-sharing). */
@Composable
fun ShareRoute(viewModel: ShareViewModel, name: String, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ShareScreen(
        state = state,
        name = name,
        actions = ShareActions(
            onBack = onBack,
            onQuery = viewModel::query,
            onShare = viewModel::share,
            onRetry = viewModel::retry,
            onDismissFailure = viewModel::dismissFailure,
        ),
    )
}

/** What the user can do on the share screen. */
data class ShareActions(
    val onBack: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onShare: (Sharee) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDismissFailure: () -> Unit = {},
)

/**
 * Searching users and groups and sharing the list or calendar [name] with them, above who it is shared with. Shares
 * are only added here; the screen says that they are changed or removed in Nextcloud.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(state: ShareUiState, name: String, actions: ShareActions, modifier: Modifier = Modifier) {
    val snackbars = remember { SnackbarHostState() }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.share_title, name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.share_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            state.loadError != null -> Box(Modifier.padding(padding)) {
                val text = when (state.loadError) {
                    NextcloudError.Unreachable -> stringResource(R.string.share_offline)
                    NextcloudError.Unauthorized -> stringResource(R.string.sync_problem_credentials)
                    else -> stringResource(R.string.share_load_failed, name)
                }
                Notice(text, stringResource(R.string.share_retry), actions.onRetry)
            }

            else -> ShareContent(state, actions, Modifier.padding(padding))
        }
    }
    FailureSnackbar(state.failed, name, snackbars, actions.onDismissFailure)
}

@Composable
private fun ShareContent(state: ShareUiState, actions: ShareActions, modifier: Modifier) {
    LazyColumn(modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = actions.onQuery,
                label = { Text(stringResource(R.string.share_search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        when {
            state.searchFailed -> item { Hint(stringResource(R.string.share_search_failed)) }

            // Matches that already have access are listed under "Shared with", so only an empty answer is "nobody".
            state.searched && state.results.isEmpty() -> item { Hint(stringResource(R.string.share_no_match)) }
        }
        items(state.offered, key = { "found:${it.principal}" }) { sharee ->
            ShareeRow(sharee, sharing = sharee.principal in state.sharing, onShare = { actions.onShare(sharee) })
        }
        item {
            HorizontalDivider()
            Text(
                stringResource(R.string.share_shared_with),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        }
        if (state.shares.isEmpty()) item { Hint(stringResource(R.string.share_nobody)) }
        items(state.shares, key = { "shared:${it.sharee.principal}" }) { SharedRow(it) }
        item { Hint(stringResource(R.string.share_nextcloud_hint)) }
    }
}

/** A user or group found by the search, shared with by one tap on its button. */
@Composable
private fun ShareeRow(sharee: Sharee, sharing: Boolean, onShare: () -> Unit) {
    val name = sharee.displayName()
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = if (sharee.group) ({ Text(stringResource(R.string.share_group)) }) else null,
        trailingContent = {
            if (sharing) {
                val progress = stringResource(R.string.share_in_progress, name)
                CircularProgressIndicator(Modifier.size(PROGRESS_SIZE.dp).semantics { contentDescription = progress })
            } else {
                IconButton(onClick = onShare) {
                    Icon(painterResource(R.drawable.ic_person_add), stringResource(R.string.share_with, name))
                }
            }
        },
    )
}

/** A user or group the list or calendar is shared with, marked when they may only read. */
@Composable
private fun SharedRow(share: Share) {
    val details = listOfNotNull(
        stringResource(R.string.share_group).takeIf { share.sharee.group },
        stringResource(R.string.share_read_only).takeIf { !share.writable },
    )
    ListItem(
        headlineContent = { Text(share.sharee.displayName()) },
        supportingContent = if (details.isEmpty()) null else ({ Text(joined(details)) }),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Says that sharing [name] with [failed] did not work (spec sharing, "Failed share"). */
@Composable
private fun FailureSnackbar(failed: Sharee?, name: String, snackbars: SnackbarHostState, onDismiss: () -> Unit) {
    val message = failed?.let { stringResource(R.string.share_failed, name, it.displayName()) } ?: return
    LaunchedEffect(failed) {
        snackbars.showSnackbar(message)
        onDismiss()
    }
}

/**
 * Offers to share a list or calendar the user has just created (spec sharing, "Sharing a new list"): "Share" opens
 * its share screen through [onShare], "Not now" leaves it unshared.
 */
@Composable
fun ShareNowDialog(name: String, onShare: () -> Unit, onDismiss: () -> Unit) {
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_now_title, name)) },
        text = { Text(stringResource(R.string.share_now_text)) },
        confirmButton = { TextButton(onClick = onShare) { Text(stringResource(R.string.share_now_share)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.share_now_later)) } },
    )
}

/** The display name, or the last part of the principal when the server reports none. */
private fun Sharee.displayName(): String = name ?: principal.substringAfterLast('/')

private const val PROGRESS_SIZE = 24

/** The button that opens the share screen of the list or calendar [name] (design D4 of list-sharing). */
@Composable
fun ShareButton(name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_person_add), stringResource(R.string.share_button, name))
    }
}
