package io.github.tycho991.kombu

import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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
        ActivityScenario.launch(MainActivity::class.java).use {
            assertTrue(application.starts.activityFirst)
        }
    }

    @Test
    fun anActivityAfterAReceiverIsNoColdStart() {
        application.starts.ranInBackground()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> assertFalse(activity.coldStart) }
        }
    }
}
