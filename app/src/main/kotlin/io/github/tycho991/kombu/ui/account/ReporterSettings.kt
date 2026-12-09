package io.github.tycho991.kombu.ui.account

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.report.Reporting

/**
 * What the section "App" shows of the bug reporter (spec bug-reporting, "Turning the reporter on" and "Signing out of
 * GitHub").
 *
 * @property on whether the reporter is on.
 * @property signedIn whether a GitHub sign-in is stored.
 * @property login the GitHub login, when known.
 * @property signedOut whether the user has just signed out of GitHub; then the revoke address is shown.
 */
data class ReporterSettingsState(
    val on: Boolean = false,
    val signedIn: Boolean = false,
    val login: String? = null,
    val signedOut: Boolean = false,
)

/**
 * What the reporter's part of the section "App" can do.
 *
 * @property onSwitch turns the reporter on or off.
 * @property onSignOut signs out of GitHub.
 */
data class ReporterSettingsActions(val onSwitch: (Boolean) -> Unit = {}, val onSignOut: () -> Unit = {})

/** The reporter switch and, while signed in to GitHub, the GitHub login and the sign-out. */
@Composable
internal fun ReporterSettings(state: ReporterSettingsState, actions: ReporterSettingsActions) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = state.on, role = Role.Switch, onValueChange = actions.onSwitch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.report_switch),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = state.on, onCheckedChange = null)
    }
    SettingsHint(stringResource(R.string.report_switch_hint))
    if (state.signedIn) {
        Text(
            state.login?.let { stringResource(R.string.report_github_login, it) }
                ?: stringResource(R.string.report_github_signed_in),
            style = MaterialTheme.typography.bodyLarge,
        )
        OutlinedButton(onClick = actions.onSignOut) { Text(stringResource(R.string.report_github_sign_out)) }
    }
    if (state.signedOut) SettingsHint(stringResource(R.string.report_github_signed_out, Reporting.REVOKE_ADDRESS))
}

@Composable
private fun SettingsHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
