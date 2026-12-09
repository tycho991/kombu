package io.github.tycho991.kombu.timers

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
import androidx.core.app.AlarmManagerCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.tycho991.kombu.MainActivity
import io.github.tycho991.kombu.R

/**
 * Alarms and notifications of cooking timers on Android (design D5 of cooking-mode).
 *
 * An alarm clock (`AlarmManager.setAlarmClock`) ends each running timer: it is exact, fires in Doze and wakes
 * [TimerAlarmReceiver] even without a running process. Without exact alarms Kombu falls back to an inexact alarm
 * that may ring late. A silent, ongoing notification counts a running timer down; a ringing notification on the alarm
 * channel plays the alarm tone until the user dismisses it.
 */
class AndroidTimerSystem(private val context: Context) : TimerSystem {
    private val alarms: AlarmManager = checkNotNull(context.getSystemService(AlarmManager::class.java))
    private val notifications = NotificationManagerCompat.from(context)

    init {
        createChannels()
    }

    override val exactAlarms: Boolean get() = AlarmManagerCompat.canScheduleExactAlarms(alarms)

    override val canNotify: Boolean
        get() {
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            return granted && notifications.areNotificationsEnabled()
        }

    override fun schedule(timer: CookingTimer) {
        val at = timer.endsAt ?: return
        val ring = broadcast(timer, TimerAlarmReceiver.ACTION_RING)
        if (exactAlarms) {
            AlarmManagerCompat.setAlarmClock(alarms, at, openStep(timer), ring)
        } else {
            AlarmManagerCompat.setAndAllowWhileIdle(alarms, AlarmManager.RTC_WAKEUP, at, ring)
        }
    }

    override fun unschedule(timer: CookingTimer) {
        alarms.cancel(broadcast(timer, TimerAlarmReceiver.ACTION_RING))
    }

    override fun showRunning(timer: CookingTimer) {
        val builder = NotificationCompat.Builder(context, RUNNING_CHANNEL)
            .setSmallIcon(R.drawable.ic_restaurant)
            .setContentTitle(timer.recipeName)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(openStep(timer))
        val endsAt = timer.endsAt
        if (endsAt == null) {
            val left = DateUtils.formatElapsedTime(timer.remaining(0) / MILLIS_PER_SECOND)
            builder.setContentText(context.getString(R.string.timer_paused_text, timer.step, timer.label, left))
                .addAction(
                    0,
                    context.getString(R.string.timer_resume),
                    broadcast(timer, TimerAlarmReceiver.ACTION_RESUME),
                )
        } else {
            builder.setContentText(context.getString(R.string.timer_running_text, timer.step, timer.label))
                .setWhen(endsAt)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .addAction(
                    0,
                    context.getString(R.string.timer_pause),
                    broadcast(timer, TimerAlarmReceiver.ACTION_PAUSE),
                )
        }
        builder.addAction(
            0,
            context.getString(R.string.timer_cancel),
            broadcast(timer, TimerAlarmReceiver.ACTION_CANCEL),
        )
        post(timer, builder.build())
    }

    override fun showAlarm(timer: CookingTimer) {
        val builder = NotificationCompat.Builder(context, ALARM_CHANNEL)
            .setSmallIcon(R.drawable.ic_restaurant)
            .setContentTitle(context.getString(R.string.timer_ended_title, timer.recipeName))
            .setContentText(context.getString(R.string.timer_running_text, timer.step, timer.label))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(openStep(timer))
            .setDeleteIntent(broadcast(timer, TimerAlarmReceiver.ACTION_DISMISS))
            .addAction(
                0,
                context.getString(R.string.timer_dismiss),
                broadcast(timer, TimerAlarmReceiver.ACTION_DISMISS),
            )
            .addAction(
                0,
                context.getString(R.string.timer_extend, 1),
                broadcast(timer, TimerAlarmReceiver.ACTION_EXTEND, ONE_MINUTE_MILLIS),
            )
        timer.extensionMillis?.let { rest ->
            val minutes = (rest / ONE_MINUTE_MILLIS).toInt().coerceAtLeast(1)
            builder.addAction(
                0,
                context.getString(R.string.timer_extend, minutes),
                broadcast(timer, TimerAlarmReceiver.ACTION_EXTEND, rest),
            )
        }
        // Rings until the user acts (spec "Timers outside the app").
        post(timer, builder.build().apply { flags = flags or Notification.FLAG_INSISTENT })
    }

    override fun hide(timer: CookingTimer) {
        notifications.cancel(timer.notificationId)
    }

    private fun post(timer: CookingTimer, notification: Notification) {
        if (!canNotify) return
        try {
            notifications.notify(timer.notificationId, notification)
        } catch (ignored: SecurityException) {
            // The permission was revoked between the check and the call; cooking mode still shows the timer.
        }
    }

    /** A broadcast to [TimerAlarmReceiver]; the data URI keeps the intents of different timers and actions apart. */
    private fun broadcast(timer: CookingTimer, action: String, extendMillis: Long? = null): PendingIntent {
        val intent = Intent(context, TimerAlarmReceiver::class.java)
            .setAction(action)
            .setData("kombu-timer://${timer.id}/$action/${extendMillis ?: 0}".toUri())
            .putExtra(TimerAlarmReceiver.EXTRA_ID, timer.id)
        extendMillis?.let { intent.putExtra(TimerAlarmReceiver.EXTRA_MILLIS, it) }
        return PendingIntent.getBroadcast(context, 0, intent, PENDING_FLAGS)
    }

    /** Opens cooking mode at the timer's step (design D6). */
    private fun openStep(timer: CookingTimer): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData("kombu-cooking://${timer.localId}/${timer.step}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_LOCAL_ID, timer.localId)
            .putExtra(EXTRA_STEP, timer.step)
        return PendingIntent.getActivity(context, 0, intent, PENDING_FLAGS)
    }

    private fun createChannels() {
        val running = NotificationChannelCompat.Builder(RUNNING_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(context.getString(R.string.timer_channel_running))
            .setSound(null, null)
            .setVibrationEnabled(false)
            .build()
        val alarmAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val alarm = NotificationChannelCompat.Builder(ALARM_CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(context.getString(R.string.timer_channel_alarm))
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmAudio)
            .setVibrationEnabled(true)
            .build()
        notifications.createNotificationChannelsCompat(listOf(running, alarm))
    }

    /** The intent extras and channels of timer notifications. */
    companion object {
        /** The recipe a timer notification opens. */
        const val EXTRA_LOCAL_ID = "io.github.tycho991.kombu.extra.LOCAL_ID"

        /** The step (from 1) a timer notification opens. */
        const val EXTRA_STEP = "io.github.tycho991.kombu.extra.STEP"

        /** The channel of running timers: silent. */
        const val RUNNING_CHANNEL = "timers_running"

        /** The channel of ended timers: the alarm tone. */
        const val ALARM_CHANNEL = "timers_alarm"

        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        private const val MILLIS_PER_SECOND = 1_000L
        private const val ONE_MINUTE_MILLIS = 60_000L
    }
}

/** The current boot of the device: the system's boot count where readable, when the boot started and its uptime. */
fun currentBoot(context: Context): Boot {
    val uptime = SystemClock.elapsedRealtime()
    return Boot(
        count = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, UNKNOWN_COUNT)
            .takeIf { it != UNKNOWN_COUNT },
        bootedAt = System.currentTimeMillis() - uptime,
        uptime = uptime,
    )
}

/** What [currentBoot] reads where the system keeps no boot count. */
private const val UNKNOWN_COUNT = -1
