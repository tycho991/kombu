package io.github.tycho991.kombu.update

import android.app.Activity
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.file.Files

/** Task 5.1 of app-updates: what the updater does when the user leaves the app and comes back. */
@RunWith(RobolectricTestRunner::class)
class AppUseTest {
    private val directory: File = Files.createTempDirectory("use").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = updatePreferences(directory, ioScope)
    private val control = FakeUpdateControl()
    private val use = AppUse()
    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).get()

    private fun updates(enabled: Boolean = true): AppUpdates {
        val context = activity.applicationContext
        val notifications = UpdateNotifications(context)
        val lock = Mutex()
        return AppUpdates(
            enabled = enabled,
            versionName = "0.2.0",
            installedCode = 1,
            preferences = preferences,
            control = control,
            installer = UpdateInstaller(context, preferences, notifications, control, 1, lock) { use.screenShown },
            check = UpdateCheck(FakeReleases(), preferences, directory, 1, lock),
            results = InstallResults(preferences, notifications, lock),
        )
    }

    @After
    fun close() {
        scope.cancel()
        ioScope.cancel()
        directory.deleteRecursively()
    }

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met" }
            Thread.sleep(10)
        }
    }

    @Test
    fun `leaving is remembered for a short while`() {
        assertFalse(use.leftWithin(1))
        use.onActivityStarted(activity)
        use.onActivityStopped(activity)

        assertTrue(use.leftWithin(1))
        use.onActivityStarted(activity)
        assertFalse(use.leftWithin(1))
    }

    @Test
    fun `screens are counted`() {
        assertFalse(use.screenShown)
        use.onActivityStarted(activity)
        use.onActivityStarted(activity)
        use.onActivityStopped(activity)

        assertTrue(use.screenShown)
        use.onActivityStopped(activity)
        assertFalse(use.screenShown)
    }

    /** Kombu installed itself before, so Android 12+ installs its updates without asking. */
    private fun installedByItself() {
        val context = activity.applicationContext
        val packages = shadowOf(context.packageManager)
        packages.setInstallSourceInfo(context.packageName, context.packageName, context.packageName)
        packages.setCanRequestPackageInstalls(true)
    }

    @Test
    fun `leaving with a ready update installs a minute later, coming back drops it`() {
        installedByItself()
        runBlocking { preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0), File(directory, "a.apk"))) }
        updates().start(scope, use)
        eventually { "startAutomatic" in control.calls }

        use.onActivityStarted(activity)
        use.onActivityStopped(activity)
        eventually { "installLater(1)" in control.calls }
        use.onActivityStarted(activity)

        assertEquals("cancelPendingInstall", control.calls.last())
    }

    @Test
    fun `leaving does not start an install that Android would ask about`() {
        runBlocking { preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0), File(directory, "a.apk"))) }
        updates().start(scope, use)
        eventually { "startAutomatic" in control.calls }

        use.onActivityStarted(activity)
        use.onActivityStopped(activity)
        // Long enough for the leave handling, which reads the stored state, to finish.
        Thread.sleep(500)

        assertFalse(control.calls.any { it.startsWith("installLater") })
    }

    @Test
    fun `leaving without a ready update does nothing`() {
        updates().start(scope, use)
        use.onActivityStarted(activity)
        use.onActivityStopped(activity)
        Thread.sleep(100)

        assertFalse(control.calls.any { it.startsWith("installLater") })
    }

    @Test
    fun `the switch starts and stops the automatic checks`() {
        updates().start(scope, use)
        eventually { control.calls == listOf("startAutomatic") }

        runBlocking { preferences.setAutomatic(false) }
        eventually { control.calls == listOf("startAutomatic", "stopAutomatic") }
    }

    @Test
    fun `a build without updater schedules nothing`() {
        updates(enabled = false).start(scope, use)
        use.onActivityStarted(activity)
        use.onActivityStopped(activity)
        Thread.sleep(100)

        assertEquals(emptyList<String>(), control.calls)
    }
}
