package io.github.tycho991.kombu.timers

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import kotlin.time.Duration.Companion.minutes

/** Tasks 4.1 and 4.2 of cooking-mode: timers, their alarms, notifications and notification actions (design D5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CookingTimersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(app.filesDir, "timers-test.preferences_pb")
    private lateinit var store: DataStore<Preferences>
    private var now = 1_000_000L
    private var boot: Int? = 3
    private var bootedAt = 500_000L
    private var uptime = 500_000L
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications get() = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before
    fun setUp() {
        file.delete()
        store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    private fun timers(system: TimerSystem = AndroidTimerSystem(app)) =
        CookingTimers(store, system, boot = { Boot(boot, bootedAt, uptime) }, clock = { now })

    private fun CookingTimers.started(range: Boolean = false) = runBlocking {
        start(7, "Kuchen", 2, if (range) "10–15 Min." else "10 Min.", 10.minutes, if (range) 5.minutes else null)
    }

    private fun CookingTimers.stored(): List<CookingTimer> = runBlocking { timers.first() }

    private fun notification(timer: CookingTimer): Notification? =
        notifications.allNotifications.firstOrNull { notificationId(it) == timer.notificationId }

    private fun notificationId(notification: Notification): Int =
        notifications.activeNotifications.first { it.notification === notification }.id

    private fun Notification.actionTitles() = actions.orEmpty().map { it.title.toString() }

    private fun Notification.action(title: String): Intent =
        shadowOf(actions.first { it.title.toString() == title }.actionIntent).savedIntent

    @Test
    fun startSchedulesAnAlarmClockAndCountsDownInANotification() {
        val timers = timers()

        val timer = timers.started()

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(now + 10.minutes.inWholeMilliseconds, alarm.triggerAtMs)
        assertNotNull(alarm.alarmClockInfo)
        val shown = checkNotNull(notification(timer))
        assertEquals(AndroidTimerSystem.RUNNING_CHANNEL, shown.channelId)
        assertEquals(timer.endsAt, shown.`when`)
        assertTrue(shown.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
        assertTrue(shown.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals("Step 2 · 10 Min.", shown.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertEquals(listOf("Pause", "Cancel"), shown.actionTitles())
        assertEquals(listOf(timer), timers.stored())
    }

    @Test
    fun pauseCancelsTheAlarmAndResumeSchedulesTheRest() {
        val timers = timers()
        val timer = timers.started()
        now += 4.minutes.inWholeMilliseconds

        runBlocking { timers.pause(timer.id) }

        assertTrue(alarms.scheduledAlarms.isEmpty())
        val paused = timers.stored().single()
        assertTrue(paused.paused)
        assertEquals(6.minutes.inWholeMilliseconds, paused.remaining(now))
        assertEquals(listOf("Resume", "Cancel"), checkNotNull(notification(timer)).actionTitles())

        now += 60.minutes.inWholeMilliseconds
        runBlocking { timers.resume(timer.id) }
        assertEquals(now + 6.minutes.inWholeMilliseconds, alarms.scheduledAlarms.single().triggerAtMs)
    }

    @Test
    fun extendAddsTimeToARunningOrPausedTimer() {
        val timers = timers()
        val timer = timers.started()

        runBlocking { timers.extend(timer.id, 1.minutes) }
        assertEquals(now + 11.minutes.inWholeMilliseconds, alarms.scheduledAlarms.single().triggerAtMs)

        runBlocking { timers.pause(timer.id) }
        runBlocking { timers.extend(timer.id, 1.minutes) }
        assertEquals(12.minutes.inWholeMilliseconds, timers.stored().single().remaining(now))
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun anEndedTimerRingsInsistentlyAndCanBeExtendedByTheRestOfItsRange() {
        val timers = timers()
        val timer = timers.started(range = true)
        now += 10.minutes.inWholeMilliseconds

        runBlocking { timers.ring(timer.id) }

        val ringing = checkNotNull(notification(timer))
        assertEquals(AndroidTimerSystem.ALARM_CHANNEL, ringing.channelId)
        assertTrue(ringing.flags and Notification.FLAG_INSISTENT != 0)
        assertEquals(Notification.CATEGORY_ALARM, ringing.category)
        assertEquals(listOf("Dismiss", "+1 min", "+5 min"), ringing.actionTitles())
        assertTrue(timers.stored().single().ringing)

        runBlocking { timers.extend(timer.id, 5.minutes) }
        val extended = timers.stored().single()
        assertFalse(extended.ringing)
        assertNull(extended.extensionMillis)
        assertEquals(now + 5.minutes.inWholeMilliseconds, alarms.scheduledAlarms.single().triggerAtMs)
        assertEquals(AndroidTimerSystem.RUNNING_CHANNEL, checkNotNull(notification(timer)).channelId)
    }

    @Test
    fun cancelRemovesTheTimerItsAlarmAndItsNotification() {
        val timers = timers()
        val timer = timers.started()

        runBlocking { timers.cancel(timer.id) }

        assertTrue(timers.stored().isEmpty())
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(notification(timer))
    }

    @Test
    fun timersAreReadBackAndThoseOfAnotherBootAreDropped() {
        val timer = timers().started()

        assertEquals(listOf(timer), timers().stored())

        boot = 4
        assertTrue(timers().stored().isEmpty())
        runBlocking { timers().dropStale() }
        boot = 3
        assertTrue(timers().stored().isEmpty())
    }

    @Test
    fun withoutABootCountTheStartOfTheBootTellsAnotherBoot() {
        boot = null
        val timer = timers().started()
        uptime += 600_000

        // The clock is set forward or back by less than the device had run at the start: still the same boot.
        bootedAt += 300_000
        assertEquals(listOf(timer), timers().stored())
        bootedAt -= 3_600_000
        assertEquals(listOf(timer), timers().stored())
        bootedAt += 3_300_000

        // A reboot: the boot started after the old boot had run longer than at the start of the timer.
        bootedAt += 500_000 + 20_000
        uptime = 30_000
        assertTrue(timers().stored().isEmpty())

        // A reboot long ago: the device has run longer by now than at the start of the timer.
        uptime = 900_000
        assertTrue(timers().stored().isEmpty())
        runBlocking { timers().dropStale() }
        bootedAt -= 520_000
        uptime = 1_100_000
        assertTrue(timers().stored().isEmpty())
    }

    @Test
    fun withoutABootCountATimerStartedRightAfterTheBootSurvivesTheNetworkSettingTheClock() {
        boot = null
        uptime = 20_000
        val timer = timers().started()
        uptime += 60_000

        bootedAt += 30_000
        assertEquals(listOf(timer), timers().stored())
    }

    @Test
    fun aTimerStoredWithoutABootCountOrStartIsDropped() {
        // Kombu before 0.2.0-dev.16 stored no start of the boot and, without a readable count, no count either.
        val stored = """[{"id":"a","localId":7,"recipeName":"Kuchen","step":2,"label":"10 Min.","endsAt":1600000}]"""
        runBlocking { store.edit { it[stringPreferencesKey("timers")] = stored } }
        boot = null

        assertTrue(timers().stored().isEmpty())
    }

    @Test
    fun withoutExactAlarmsTheAlarmIsInexact() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val timers = timers()

        timers.started()

        assertFalse(timers.exactAlarms)
        val alarm = alarms.scheduledAlarms.single()
        assertNull(alarm.alarmClockInfo)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
    }

    @Test
    fun withoutNotificationPermissionTheAlarmIsStillScheduled() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val timers = timers()

        timers.started()

        assertFalse(timers.canNotify)
        assertEquals(1, alarms.scheduledAlarms.size)
        assertTrue(notifications.allNotifications.isEmpty())
    }

    // 4.2: the receiver and the notification actions

    @Test
    fun theAlarmAndEveryNotificationActionChangeTheTimer() = runBlocking {
        val timers = timers()
        val timer = timers.started(range = true)
        val running = checkNotNull(notification(timer))

        TimerAlarmReceiver.handle(timers, running.action("Pause"), timer.id)
        assertTrue(timers.stored().single().paused)
        TimerAlarmReceiver.handle(timers, checkNotNull(notification(timer)).action("Resume"), timer.id)
        assertFalse(timers.stored().single().paused)

        val ring = Intent(TimerAlarmReceiver.ACTION_RING).putExtra(TimerAlarmReceiver.EXTRA_ID, timer.id)
        now += 10.minutes.inWholeMilliseconds
        TimerAlarmReceiver.handle(timers, ring, timer.id)
        assertTrue(timers.stored().single().ringing)

        TimerAlarmReceiver.handle(timers, checkNotNull(notification(timer)).action("+1 min"), timer.id)
        assertEquals(now + 1.minutes.inWholeMilliseconds, alarms.scheduledAlarms.single().triggerAtMs)

        TimerAlarmReceiver.handle(timers, ring, timer.id)
        TimerAlarmReceiver.handle(timers, checkNotNull(notification(timer)).action("Dismiss"), timer.id)
        assertTrue(timers.stored().isEmpty())
        assertNull(notification(timer))
    }

    @Test
    fun cancelFromTheNotificationRemovesTheTimer() = runBlocking {
        val timers = timers()
        val timer = timers.started()

        TimerAlarmReceiver.handle(timers, checkNotNull(notification(timer)).action("Cancel"), timer.id)

        assertTrue(timers.stored().isEmpty())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun theRingingNotificationIsDismissedWhenSwipedAway() = runBlocking {
        val timers = timers()
        val timer = timers.started()
        timers.ring(timer.id)

        TimerAlarmReceiver.handle(
            timers,
            shadowOf(checkNotNull(notification(timer)).deleteIntent).savedIntent,
            timer.id,
        )

        assertTrue(timers.stored().isEmpty())
    }

    @Test
    fun aTimerNotificationOpensCookingModeAtItsStep() {
        val timer = timers().started()

        val open = shadowOf(checkNotNull(notification(timer)).contentIntent).savedIntent

        assertEquals(7L, open.getLongExtra(AndroidTimerSystem.EXTRA_LOCAL_ID, 0))
        assertEquals(2, open.getIntExtra(AndroidTimerSystem.EXTRA_STEP, 0))
    }
}
