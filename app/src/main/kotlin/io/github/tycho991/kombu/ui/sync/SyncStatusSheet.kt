package io.github.tycho991.kombu.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.ui.BusyWhile

/**
 * The full sync status that the status light opens (design D8 of shopping-list-layout, spec sync-indicator, "Full
 * status on tap"): the light's state as heading, the last successful sync, the problem, the pending changes, whether
 * a sync runs, and "Sync now" or, after rejected credentials, "Sign in again". Each list adds its own lines and
 * actions in [extras], such as its conflicts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncStatusSheet(
    light: SyncLight,
    lastSuccessAt: Long?,
    onDismiss: () -> Unit,
    onSyncNow: () -> Unit,
    onSignInAgain: () -> Unit,
    extras: @Composable ColumnScope.() -> Unit = {},
) {
    // The status is short: it opens fully, so that its last lines and the action are never below the screen's edge,
    // and scrolls in landscape.
    BusyWhile()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LightDot(light, size = 28)
                Text(light.summary(), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                if (lastSuccessAt == null) {
                    stringResource(R.string.sync_never)
                } else {
                    stringResource(
                        R.string.sync_last_success,
                        formatTime(lastSuccessAt, LocalConfiguration.current.locales[0]),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            light.problem?.let { problem ->
                Text(
                    problem.message(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (light.pending > 0) {
                Text(
                    pluralStringResource(R.plurals.sync_pending, light.pending, light.pending),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            extras()
            if (light.running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (light.problem == SyncProblem.CredentialsRejected) {
                Button(onClick = {
                    onDismiss()
                    onSignInAgain()
                }) { Text(stringResource(R.string.sync_sign_in_again)) }
            } else {
                OutlinedButton(onClick = onSyncNow, enabled = !light.running) {
                    Text(stringResource(R.string.sync_now))
                }
            }
        }
    }
}
