package io.github.tycho991.kombu.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.ui.brand.KelpBrand
import io.github.tycho991.kombu.update.CheckFailure
import io.github.tycho991.kombu.update.CheckOutcome
import io.github.tycho991.kombu.update.ManualCheck

/**
 * The account screen's section "App" (design D6 of app-updates): the installed version, in builds with a report target
 * the [reporter] switch (spec bug-reporting), and in builds that update themselves the channel, the switch for
 * automatic updates, a ready update and the manual check.
 */
@Composable
fun AppSection(
    state: AppUpdatesUiState,
    actions: AppUpdatesActions,
    reporter: ReporterSettingsState? = null,
    reporterActions: ReporterSettingsActions = ReporterSettingsActions(),
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.account_app_section), style = MaterialTheme.typography.titleMedium)
        KelpBrand(72.dp, Modifier.align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.update_version, state.versionName), style = MaterialTheme.typography.bodyLarge)
        reporter?.let { ReporterSettings(it, reporterActions) }
        if (!state.enabled) return@Column
        Channel(state, actions.onChoose)
        Automatic(state.automatic, actions.onAutomatic)
        if (!state.canInstall) {
            Hint(stringResource(R.string.update_not_allowed))
            OutlinedButton(onClick = actions.onAllow) { Text(stringResource(R.string.update_allow)) }
        }
        state.ready?.let { version ->
            Text(stringResource(R.string.update_ready, version.toString()), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = actions.onInstall) { Text(stringResource(R.string.update_install_now)) }
        }
        if (state.installFailed) Hint(stringResource(R.string.update_install_failed))
        if (state.installing) Hint(stringResource(R.string.update_installing))
        OutlinedButton(onClick = actions.onCheck, enabled = state.manual != ManualCheck.Running) {
            Text(stringResource(R.string.update_check))
        }
        manualText(state.manual)?.let { Hint(it) }
    }
}

@Composable
private fun Channel(state: AppUpdatesUiState, onChoose: (ReleaseChannel) -> Unit) {
    Text(stringResource(R.string.update_channel), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ReleaseChannel.STABLE to R.string.update_channel_stable,
            ReleaseChannel.DEV to R.string.update_channel_dev,
        ).forEach { (channel, label) ->
            FilterChip(
                selected = state.channel == channel,
                onClick = { onChoose(channel) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    Hint(stringResource(R.string.update_channel_hint))
    if (state.waitingForStable) Hint(stringResource(R.string.update_channel_waiting, state.versionName))
}

@Composable
private fun Automatic(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.update_automatic),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = on, onCheckedChange = null)
    }
    Hint(stringResource(R.string.update_automatic_hint))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun manualText(manual: ManualCheck): String? = when (manual) {
    ManualCheck.Idle -> null

    ManualCheck.Running -> stringResource(R.string.update_checking)

    is ManualCheck.Done -> when (val outcome = manual.outcome) {
        CheckOutcome.UpToDate -> stringResource(R.string.update_up_to_date)

        // The ready update is shown above with its install action.
        is CheckOutcome.Ready -> null

        is CheckOutcome.Failed -> stringResource(
            when (outcome.reason) {
                CheckFailure.NETWORK -> R.string.update_failed_network
                CheckFailure.LIMITED -> R.string.update_failed_limited
                CheckFailure.SERVER -> R.string.update_failed_server
                CheckFailure.DAMAGED -> R.string.update_failed_damaged
                CheckFailure.STORAGE -> R.string.update_failed_storage
            },
        )
    }
}
