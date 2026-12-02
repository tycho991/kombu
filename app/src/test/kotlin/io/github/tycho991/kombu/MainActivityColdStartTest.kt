package io.github.tycho991.kombu

import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.tycho991.kombu.timers.TimerAlarmReceiver
import io.github.tycho991.kombu.update.UpdateCheckWorker
import io.github.tycho991.kombu.update.UpdatedReceiver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** MainActivity takes the process's cold-start answer (design D8 of app-icon). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class MainActivityColdStartTest {
    private val application = ApplicationProvider.getApplicationContext<KombuApplication>()

    @Before
    fun stillMotif() {
        // Without Compose's test clock, Robolectric would draw the login screen's moving motif without pause.
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun theFirstActivityAsksForTheColdStart() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(application.starts.activityFirst)
            // Robolectric's clocks put the launch inside the window of a cold start.
            scenario.onActivity { activity -> assertTrue(activity.coldStart) }
        }
    }

    @Test
    fun theTimerReceiverMarksTheProcessAlsoForAnIntentItIgnores() {
        TimerAlarmReceiver().onReceive(application, Intent())

        assertFalse(application.starts.coldStart(nowMillis = 10_100, processStartMillis = 10_000))
    }

    @Test
    fun theUpdateReceiverMarksTheProcessAlsoForAnIntentItIgnores() {
        UpdatedReceiver().onReceive(application, Intent("io.github.tycho991.kombu.OTHER"))

        assertFalse(application.starts.coldStart(nowMillis = 10_100, processStartMillis = 10_000))
    }

    @Test
    fun creatingAWorkerWithKombusConfigurationMarksTheProcess() {
        // WorkManager asks the factory first and falls back to its default, so the worker is still created.
        TestListenableWorkerBuilder<UpdateCheckWorker>(application)
            .setWorkerFactory(application.workManagerConfiguration.workerFactory)
            .build()

        assertFalse(application.starts.coldStart(nowMillis = 10_100, processStartMillis = 10_000))
    }

    @Test
    fun anActivityAfterAReceiverIsNoColdStart() {
        application.starts.ranInBackground()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> assertFalse(activity.coldStart) }
        }
    }
}
