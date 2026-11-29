package io.github.tycho991.kombu

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Design D5 of recipe-share-import: one activity instance, so that a second shared recipe reaches onNewIntent instead
 * of only bringing the task of the first share to the front, and Kombu takes plain text shared from other apps.
 */
@RunWith(RobolectricTestRunner::class)
class MainActivityLaunchModeTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun theActivityIsASingleTaskInstance() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
    }

    @Test
    fun plainTextSharedFromOtherAppsResolvesToKombu() {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(context.packageName)

        val targets = context.packageManager.queryIntentActivities(share, PackageManager.MATCH_DEFAULT_ONLY)

        assertTrue(targets.any { it.activityInfo.name == MainActivity::class.java.name })
    }
}
