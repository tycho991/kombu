package io.github.tycho991.kombu.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Receives the package installer's result for an update and hands it to [InstallResults] (design D5). */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val provider = context.applicationContext as? UpdateComponentsProvider ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        val pending = goAsync()
        scope.launch {
            try {
                provider.updateComponents.results.handle(status, confirmation)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

/**
 * What the installer's result means for the ready update (design D5): a confirmation is offered through a
 * notification and also handed to [openNow], which opens it at once while Kombu is on screen; a success clears the
 * update, a refusal rejects its version, and anything else keeps it for the next attempt.
 */
class InstallResults(
    private val preferences: UpdatePreferences,
    private val notifications: UpdateNotifications,
    /** The lock of the ready update, shared with [UpdateCheck]. */
    private val lock: Mutex = Mutex(),
    private val openNow: (Intent) -> Unit = {},
) {
    /** Handles [status], with Android's [confirmation] when it needs one. */
    suspend fun handle(status: Int, confirmation: Intent?): Unit = lock.withLock {
        val ready = preferences.ready.first()
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                if (ready != null && confirmation != null) {
                    // Also posted when the confirmation opens at once: Android may drop that start without a sign.
                    notifications.confirm(ready.version, confirmation)
                    openNow(confirmation)
                }

            PackageInstaller.STATUS_SUCCESS -> {
                notifications.cancel()
                preferences.clearReady()
                ready?.file?.delete()
            }

            in REFUSED -> {
                notifications.cancel()
                ready?.let {
                    preferences.reject(it.version)
                    it.file.delete()
                }
            }

            // Aborted (also a dismissed confirmation), blocked or out of storage: offered again at the next check. The
            // confirmation's notification would only open the ended session.
            else -> notifications.cancel()
        }
    }

    private companion object {
        /** Results that will not change by trying again with the same APK, such as another signing key. */
        val REFUSED = setOf(
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INVALID,
        )
    }
}
