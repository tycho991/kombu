package io.github.tycho991.kombu.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tycho991.kombu.BuildConfig
import io.github.tycho991.kombu.KombuApplication
import io.github.tycho991.kombu.recordUpdateError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Removes the update notification once Kombu was replaced by its ready update (design D5): the install kills the
 * process before its success arrives, and Android keeps an app's notifications across an update. A replacement by an
 * older version, for example installed by hand, leaves it.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // A process this broadcast started is not started to show an activity; mark it before anything else runs
        // (design D8 of app-icon).
        (context.applicationContext as? KombuApplication)?.starts?.ranInBackground()
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val provider = context.applicationContext as? UpdateComponentsProvider ?: return
        val pending = goAsync()
        scope.launch {
            try {
                provider.updateComponents.results.replaced(BuildConfig.VERSION_CODE.toLong())
            } catch (failure: IOException) {
                // The state could not be read; the next start cleans up.
                recordUpdateError(context, failure)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
