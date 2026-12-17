package io.github.tycho991.kombu.stores

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A position of the device: where it is and how accurate that is, in meters (design D4 of store-detection). */
data class Fix(val latitude: Double, val longitude: Double, val accuracyMeters: Double)

/** Where the device is, read only when asked and never kept (design D4 of store-detection). */
interface LocationSource {
    /** Whether the user granted the precise location, without which no position is read. */
    val precise: Boolean

    /** The current position, or `null` without precise location, without an enabled provider or on timeout. */
    suspend fun current(): Fix?
}

/** How long a position may take, in milliseconds (design D4 of store-detection). */
private const val FIX_TIMEOUT_MILLIS = 15_000L

/** [LocationSource] over Android's own `LocationManager`, without Google Play Services. */
class AndroidLocationSource(private val context: Context) : LocationSource {
    override val precise: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun current(): Fix? {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = manager?.takeIf { precise }?.let(::enabledProvider)
        val location = provider?.let { withTimeoutOrNull(FIX_TIMEOUT_MILLIS) { read(manager, it) } }
        return location?.let {
            Fix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy.toDouble() else Double.NaN)
        }
    }

    /** The first enabled provider of `fused`, `network` and `gps`, or `null`. */
    private fun enabledProvider(manager: LocationManager): String? = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
    }.firstOrNull { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }

    // The caller checked the precise permission through `precise`; a permission revoked since gives a
    // SecurityException, which reads as no position.
    @SuppressLint("MissingPermission")
    private suspend fun read(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    // Resuming needs no thread of its own.
                    Runnable::run,
                ) { location -> if (continuation.isActive) continuation.resume(location) }
            } catch (_: SecurityException) {
                continuation.resume(null)
            }
        }
}
