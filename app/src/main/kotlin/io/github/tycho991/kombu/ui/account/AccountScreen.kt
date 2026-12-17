package io.github.tycho991.kombu.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.theme.KombuTheme

private val ContentPadding = 24.dp
private val ItemSpacing = 16.dp

/**
 * The settings screen (spec app-settings, "Sections of the settings screen"). Its section "Account" shows the
 * signed-in [server] and [loginName] and offers logout after a confirmation. The confirmation names the
 * [unsyncedChanges] that a logout would lose (spec nextcloud-account, "Logout revokes the app password"). Below it,
 * the section "App" shows the version and the updater.
 */
@Composable
fun AccountScreen(
    server: String,
    loginName: String,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    unsyncedChanges: Int = 0,
    /** The section "App" with the version and the updater (spec app-updates); left out when `null`. */
    updates: AppUpdatesUiState? = null,
    updateActions: AppUpdatesActions = AppUpdatesActions(),
    /** The reporter's part of the section "App" (spec bug-reporting); left out when `null`. */
    reporter: ReporterSettingsState? = null,
    reporterActions: ReporterSettingsActions = ReporterSettingsActions(),
    /** The store detection part of the section "App" (spec store-detection); left out when `null`. */
    stores: (@Composable () -> Unit)? = null,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).verticalScroll(rememberScrollState()).padding(ContentPadding),
            verticalArrangement = Arrangement.spacedBy(ItemSpacing),
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.account_back)) }
            Text(text = stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
            Text(text = stringResource(R.string.settings_account), style = MaterialTheme.typography.titleMedium)
            LabeledValue(stringResource(R.string.account_server), server)
            LabeledValue(stringResource(R.string.account_login_name), loginName)
            Button(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.account_sign_out))
            }
            updates?.let { AppSection(it, updateActions, reporter, reporterActions) }
            stores?.let {
                if (updates == null) {
                    Text(stringResource(R.string.account_app_section), style = MaterialTheme.typography.titleMedium)
                }
                it()
            }
        }
    }
    if (confirming) {
        BusyWhile()
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.logout_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ItemSpacing)) {
                    Text(stringResource(R.string.logout_confirm_text))
                    if (unsyncedChanges > 0) {
                        Text(
                            text =
                            pluralStringResource(R.plurals.logout_confirm_unsynced, unsyncedChanges, unsyncedChanges),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onLogout()
                }) { Text(stringResource(R.string.logout_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.logout_dismiss)) }
            },
        )
    }
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview(showBackground = true)
@Composable
private fun AccountScreenPreview() {
    KombuTheme {
        AccountScreen(server = "https://cloud.example.com", loginName = "alex", onBack = {}, onLogout = {})
    }
}
