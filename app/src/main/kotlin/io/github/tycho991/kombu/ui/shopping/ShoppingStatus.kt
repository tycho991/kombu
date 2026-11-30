package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.ui.recipes.list.shortTime

/** When the lists were last synced, the problem, pending changes and conflicts, and "Sync now" (design D7). */
@Composable
internal fun StatusLine(state: ShoppingUiState, actions: ShoppingActions) {
    val locale = LocalConfiguration.current.locales[0]
    val headline = when {
        state.running -> stringResource(R.string.sync_running)
        state.problem == SyncProblem.CredentialsRejected -> stringResource(R.string.bar_sign_in)
        state.problem == SyncProblem.Offline -> stringResource(R.string.bar_offline)
        state.problem != null -> stringResource(R.string.bar_failed)
        state.lastSuccessAt == null -> stringResource(R.string.bar_never)
        else -> stringResource(R.string.bar_synced_at, shortTime(state.lastSuccessAt, locale))
    }
    val pending = state.counts?.pending ?: 0
    val conflicts = state.counts?.conflicts ?: 0
    val parts = listOfNotNull(
        headline,
        pluralStringResource(R.plurals.bar_pending, pending, pending).takeIf { pending > 0 },
        pluralStringResource(R.plurals.shopping_conflicts, conflicts, conflicts).takeIf { conflicts > 0 },
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.running) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (state.problem == SyncProblem.CredentialsRejected) {
                TextButton(onClick = actions.onSignInAgain) { Text(stringResource(R.string.shopping_sign_in)) }
            } else if (!state.running) {
                TextButton(onClick = actions.onSyncNow) { Text(stringResource(R.string.shopping_sync_now)) }
            }
        }
    }
}

/** The notices for a read-only list and a list gone from the account (design D5). */
@Composable
internal fun Notices(state: ShoppingUiState, actions: ShoppingActions) {
    val list = state.list ?: return
    when {
        list.state == TaskListState.GONE -> Notice(
            stringResource(R.string.shopping_list_gone),
            stringResource(R.string.lists_stop_confirm),
            actions.onStopUsing,
        )

        !list.writable -> Notice(stringResource(R.string.shopping_read_only))
    }
}

/** The empty state before any list is chosen, with "Manage lists". */
@Composable
internal fun NoList(onManageLists: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.shopping_no_list), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onManageLists) { Text(stringResource(R.string.lists_title)) }
    }
}
