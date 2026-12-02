package io.github.tycho991.kombu

import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** MainActivity takes the process's cold-start answer (design D8 of app-icon). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class MainActivityColdStartTest {
    @Test
    fun anActivityAfterAReceiverIsNoColdStart() {
        val application = ApplicationProvider.getApplicationContext<KombuApplication>()
        // Without Compose's test clock, Robolectric would draw the login screen's moving motif without pause.
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        application.starts.ranInBackground()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> assertFalse(activity.coldStart) }
        }
    }
}
