package io.github.tycho991.kombu.ui.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.ui.MainDispatcherRule
import io.github.tycho991.kombu.update.FakeUpdateControl
import io.github.tycho991.kombu.update.ManualCheck
import io.github.tycho991.kombu.update.ReadyUpdate
import io.github.tycho991.kombu.update.appUpdates
import io.github.tycho991.kombu.update.updatePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.file.Files

/** Task 6.2 of app-updates: what the section's actions do. */
@RunWith(RobolectricTestRunner::class)
class AppUpdatesViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("updates-vm").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = updatePreferences(directory, scope)
    private val control = FakeUpdateControl()

    private fun viewModel(versionName: String = "0.2.0", enabled: Boolean = true) =
        main.track(AppUpdatesViewModel(appUpdates(context, preferences, control, versionName, enabled)))

    @After
    fun close() {
        scope.cancel()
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
    fun `the channel and the switch are stored`() = runBlocking {
        val model = viewModel()

        model.choose(ReleaseChannel.DEV)
        model.setAutomatic(false)

        eventually { model.state.value.channel == ReleaseChannel.DEV && !model.state.value.automatic }
        assertEquals(ReleaseChannel.DEV, preferences.channel.first())
        assertFalse(preferences.automatic.first())
    }

    @Test
    fun `a dev version on Stable waits for the next stable release`() {
        val model = viewModel("0.3.0-dev.2")
        eventually { model.state.value.waitingForStable }

        model.choose(ReleaseChannel.DEV)

        eventually { !model.state.value.waitingForStable }
    }

    @Test
    fun `a dev version on Stable does not wait when a stable update is ready`() = runBlocking {
        val apk = File(directory, "kombu-0.3.0.apk").apply { writeText("apk") }
        preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0), apk))
        val model = viewModel("0.3.0-dev.2")

        eventually { model.state.value.ready == ReleaseVersion(0, 3, 0) }
        assertFalse(model.state.value.waitingForStable)
    }

    @Test
    fun `choosing Stable drops a ready dev update`() = runBlocking {
        val apk = File(directory, "kombu-0.3.0-dev.2.apk").apply { writeText("apk") }
        preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0, 2), apk))
        preferences.setChannel(ReleaseChannel.DEV)
        val model = viewModel("0.3.0-dev.1")

        model.choose(ReleaseChannel.STABLE)

        // The entry is forgotten first, then the file is deleted.
        eventually {
            model.state.value.channel == ReleaseChannel.STABLE && model.state.value.ready == null && !apk.exists()
        }
        assertTrue(model.state.value.waitingForStable)
    }

    @Test
    fun `a build without the updater does not ask Android about installing`() {
        // Android throws when an app without the install permission asks; such a build must not ask at all.
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        val model = viewModel(enabled = false)

        model.refresh()

        assertTrue(model.state.value.canInstall)
    }

    @Test
    fun `the manual check follows the scheduler`() {
        val model = viewModel()

        model.checkNow()
        control.manual.value = ManualCheck.Running

        assertEquals(listOf("checkNow"), control.calls)
        eventually { model.state.value.manual == ManualCheck.Running }
    }

    @Test
    fun `install now, allowed or not`() = runBlocking {
        val apk = File(directory, "kombu-0.3.0.apk").apply { writeText("apk") }
        preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0), apk))
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        val model = viewModel()
        eventually { model.state.value.ready == ReleaseVersion(0, 3, 0) && !model.state.value.canInstall }

        model.installNow()
        assertTrue(context.packageManager.packageInstaller.allSessions.isEmpty())

        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        model.refresh()
        eventually { model.state.value.canInstall }
        model.installNow()

        eventually { context.packageManager.packageInstaller.allSessions.isNotEmpty() }
        assertFalse(model.state.value.installFailed)
    }
}
