package io.github.tycho991.kombu.ui.stores

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.StoreSettings
import io.github.tycho991.kombu.stores.StoreDetection
import kotlinx.coroutines.launch

/**
 * The store detection part of the settings section "App" (design D8 of store-detection): the switch with its hint,
 * the hints for approximate and denied location, and the OpenStreetMap server.
 */
@Composable
fun StoreSettingsSection(stores: StoreDetection) {
    val settings by stores.preferences.settings.collectAsStateWithLifecycle(initialValue = null)
    settings?.let { StoreSettingsContent(stores, it) }
}

@Composable
private fun StoreSettingsContent(stores: StoreDetection, settings: StoreSettings) {
    val context = LocalContext.current
    // Read again on every return to the screen and after the question: the user may change it in Android's settings.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose {}
    }
    // Read again when the settings change too, such as when the switch turns on after the question.
    val access = remember(checks, settings) { locationAccess(context) }
    val scope = rememberCoroutineScope()
    val turnOn = rememberTurnOnStores(stores.preferences, settings) { checks++ }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(
                value = settings.enabled,
                role = Role.Switch,
                onValueChange = { on -> if (on) turnOn() else scope.launch { stores.preferences.setEnabled(false) } },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.store_detection),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = settings.enabled, onCheckedChange = null)
        }
        Hint(stringResource(R.string.store_detection_hint))
        if (settings.enabled) {
            when (access) {
                LocationAccess.PRECISE -> Unit
                LocationAccess.APPROXIMATE -> Hint(stringResource(R.string.store_location_approximate))
                LocationAccess.DENIED -> Hint(stringResource(R.string.store_location_denied))
            }
        }
        ServerField(stores, settings)
    }
}

/** The server's address, which only an `https` address replaces; a new host while detection is on asks again. */
@Composable
private fun ServerField(stores: StoreDetection, settings: StoreSettings) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable(settings.endpoint) { mutableStateOf(settings.endpoint) }
    var refused by rememberSaveable { mutableStateOf(false) }
    var askAgain by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            refused = false
        },
        label = { Text(stringResource(R.string.store_server)) },
        singleLine = true,
        isError = refused,
        supportingText = if (refused) {
            { Text(stringResource(R.string.store_server_https)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(
        onClick = {
            scope.launch {
                refused = !stores.preferences.setEndpoint(text)
                askAgain = !refused && settings.enabled
            }
        },
        enabled = text.trim() != settings.endpoint,
    ) { Text(stringResource(R.string.store_server_save)) }
    if (askAgain && settings.enabled && !settings.agreed) {
        AgreementDialog(
            host = settings.host,
            onAgree = {
                askAgain = false
                scope.launch { stores.preferences.agree(settings.host) }
            },
            onCancel = {
                askAgain = false
                scope.launch { stores.preferences.setEnabled(false) }
            },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
