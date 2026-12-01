package io.github.tycho991.kombu.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Removes the update notification once Kombu was replaced by an update (design D5): the install kills the process
 * before its success arrives, and Android keeps an app's notifications across an update.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) UpdateNotifications.cancel(context)
    }
}
