package io.github.tycho991.kombu.ui.stores

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.StorePreferences
import io.github.tycho991.kombu.data.tasks.StoreSettings
import io.github.tycho991.kombu.stores.StoreDetection
import io.github.tycho991.kombu.ui.BusyWhile
import kotlinx.coroutines.launch

/** How far the user lets Kombu know where the device is. */
enum class LocationAccess {
    /** Precise location: stores are detected. */
    PRECISE,

    /** Only approximate location: no store is detected, but one can be chosen. */
    APPROXIMATE,

    /** No location. */
    DENIED,
}

/** The location access Android grants Kombu now. */
internal fun locationAccess(context: Context): LocationAccess {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        granted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.PRECISE
        granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationAccess.APPROXIMATE
        else -> LocationAccess.DENIED
    }
}

/**
 * How Kombu asks for the location permissions: Android's own question, or in tests a stand-in that decides at once
 * and then calls back.
 */
fun interface AskLocation {
    /** Asks, and calls [onDone] once the user answered. */
    fun ask(onDone: () -> Unit)
}

/** A replacement for Android's permission question; `null` asks Android. */
internal val LocalAskLocation = staticCompositionLocalOf<AskLocation?> { null }

/**
 * The steps of turning store detection on (spec "Turning store detection on"): the agreement naming the server's
 * host, unless the user agreed for it before, then the location permissions; afterwards the switch is on whatever
 * the user granted. Cancelling the agreement leaves it off and asks for no permission. Returns the function that
 * starts the steps; [onDone] runs after them.
 */
@Composable
internal fun rememberTurnOnStores(
    preferences: StorePreferences,
    settings: StoreSettings,
    onDone: () -> Unit = {},
): () -> Unit {
    val scope = rememberCoroutineScope()
    var asking by rememberSaveable { mutableStateOf(false) }
    val finish: () -> Unit = {
        scope.launch {
            preferences.setEnabled(true)
            onDone()
        }
    }
    val launcher = rememberLauncherForActivityResult(RequestMultiplePermissions()) { finish() }
    val replacement = LocalAskLocation.current
    val askLocation: () -> Unit = {
        replacement?.ask(finish) ?: launcher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        )
    }
    if (asking) {
        AgreementDialog(
            host = settings.host,
            onAgree = {
                asking = false
                scope.launch {
                    preferences.agree(settings.host)
                    askLocation()
                }
            },
            onCancel = { asking = false },
        )
    }
    return { if (settings.agreed) askLocation() else asking = true }
}

/**
 * Asks for the agreement again while store detection is on but not agreed for the current server, as after the
 * server changed (spec "Agreeing again after a new server"). It follows from the stored state, so a question left
 * open comes back on the next visit of the screen; cancelling turns detection off.
 */
@Composable
internal fun AgreeAgain(stores: StoreDetection, settings: StoreSettings) {
    if (!settings.enabled || settings.agreed) return
    val scope = rememberCoroutineScope()
    AgreementDialog(
        host = settings.host,
        onAgree = { scope.launch { stores.preferences.agree(settings.host) } },
        onCancel = { scope.launch { stores.turnOff() } },
    )
}

/** Asks whether Kombu may send a rounded position to the OpenStreetMap server at [host]. */
@Composable
internal fun AgreementDialog(host: String, onAgree: () -> Unit, onCancel: () -> Unit) {
    BusyWhile()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.store_agree_title)) },
        text = { Text(stringResource(R.string.store_agree_text, host)) },
        confirmButton = { TextButton(onClick = onAgree) { Text(stringResource(R.string.store_agree)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.store_agree_cancel)) } },
    )
}
