package io.github.tycho991.kombu.update

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.releaseclient.ReleaseVersion

/**
 * The one notification of the updater (design D5): an update is ready and needs a confirmation, or Kombu may not
 * install apps. Without the notification permission nothing is posted; the account screen shows the same.
 */
class UpdateNotifications(private val context: Context) {
    private val notifications = NotificationManagerCompat.from(context)

    /**
     * [version] is ready, and tapping opens Android's [confirmation] (spec "Installing in the background"); [silent]
     * while the confirmation is already open on screen.
     */
    fun confirm(version: ReleaseVersion, confirmation: Intent, silent: Boolean = false) {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PENDING_FLAGS,
        )
        post(version, context.getString(R.string.update_notification_confirm), open, silent)
    }

    /** [version] is ready, but Kombu may not install apps; tapping opens the setting (spec "Permission to install"). */
    fun notAllowed(version: ReleaseVersion, setting: Intent) {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(setting).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PENDING_FLAGS,
        )
        post(version, context.getString(R.string.update_notification_not_allowed), open)
    }

    /** Removes the notification, once the update is installed or gone. */
    fun cancel() {
        cancel(context)
    }

    private fun post(version: ReleaseVersion, text: String, open: PendingIntent, silent: Boolean = false) {
        if (!canNotify()) return
        notifications.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.update_channel_name))
                .build(),
        )
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_restaurant)
            .setContentTitle(context.getString(R.string.update_notification_title, version.toString()))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(silent)
            .build()
        try {
            notifications.notify(TAG, ID, notification)
        } catch (ignored: SecurityException) {
            // The permission was revoked between the check and the call; the account screen still shows the update.
        }
    }

    private fun canNotify(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return granted && notifications.areNotificationsEnabled()
    }

    /** The channel and identity of the update notification. */
    companion object {
        /** The notification channel of updates. */
        const val CHANNEL = "updates"

        /** The tag of the update notification, apart from the timers' notifications. */
        const val TAG = "update"

        /** The id of the update notification under [TAG]. */
        const val ID = 1

        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        /** Removes the update notification of [context]'s app. */
        fun cancel(context: Context) {
            NotificationManagerCompat.from(context).cancel(TAG, ID)
        }
    }
}
