package io.github.tycho991.kombu.update

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.BuildConfig
import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorKind
import io.github.tycho991.kombu.errorLogStore
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.nio.file.Files
import java.time.Duration

/** Tasks 5.1–5.3 of app-updates: waiting while in use, starting the install, its results and the notification. */
@RunWith(RobolectricTestRunner::class)
class UpdateInstallerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("installer").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = updatePreferences(directory, scope)
    private val control = FakeUpdateControl()
    private val notifications = UpdateNotifications(context)
    private var inUse = false
    private val lock = Mutex()
    private val installer =
        UpdateInstaller(context, preferences, notifications, control, ReleaseVersion(0, 2, 0).code, lock) { inUse }
    private val opened = mutableListOf<Intent>()
    private var onScreen = false
    private val results = InstallResults(
        preferences,
        notifications,
        lock,
        openNow = { confirmation -> if (onScreen) opened += confirmation },
    )
    private val apk = File(directory, "kombu-0.3.0.apk").apply { writeText("apk bytes") }
    private val version = ReleaseVersion(0, 3, 0)
    private val shown get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        // Robolectric has no boot count; Android has one since API 24.
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, BOOT)
    }

    @After
    fun close() {
        scope.cancel()
        directory.deleteRecursively()
    }

    private fun ready() = runBlocking { preferences.setReady(ReadyUpdate(version, apk)) }

    private val sessions get() = context.packageManager.packageInstaller.allSessions

    /** The time [minutes] ago in this boot. */
    private fun madeAgo(minutes: Long): SessionTime {
        val now = now(context)
        return now.copy(wall = now.wall - minutes * 60_000, elapsed = now.elapsed - minutes * 60_000)
    }

    /** Robolectric does not mark a committed session as Android does; this test helper does. */
    private fun markCommitted() {
        sessions.forEach { PackageInstaller.SessionInfo::class.java.getField("isCommitted").setBoolean(it, true) }
    }

    @Test
    fun `nothing ready, nothing to do`() = runBlocking {
        installer.installWhenIdle()

        assertEquals(InstallStart.NOTHING_READY, installer.install(byUser = true))
        assertEquals(emptyList<String>(), control.calls)
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `in use, the install waits 15 minutes`() = runBlocking {
        ready()
        inUse = true

        installer.installWhenIdle()

        assertEquals(listOf("retryInstall(15)"), control.calls)
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `not in use, the APK goes to a package installer session`() = runBlocking {
        ready()

        installer.installWhenIdle()

        val session = sessions.single()
        assertEquals(context.packageName, session.appPackageName)
    }

    @Test
    fun `a background attempt asks again under the lock whether the app is in use`() = runBlocking {
        ready()
        inUse = true

        assertEquals(InstallStart.STARTED, installer.install(byUser = false))

        assertTrue(sessions.isEmpty())
        assertEquals(listOf("retryInstall(15)"), control.calls)
    }

    @Test
    fun `install now does not wait`() = runBlocking {
        ready()
        inUse = true

        assertEquals(InstallStart.STARTED, installer.install(byUser = true))
        assertEquals(1, sessions.size)
    }

    @Test
    fun `the session asks for no user action`() {
        val params = UpdateInstaller.sessionParams("io.github.tycho991.kombu", 42)

        assertEquals(USER_ACTION_NOT_REQUIRED, params.field<Int>("requireUserAction"))
    }

    @Test
    fun `a ready entry without its file is cleared`() = runBlocking {
        ready()
        apk.delete()

        assertEquals(InstallStart.NOTHING_READY, installer.install(byUser = true))
        assertNull(preferences.ready.first())
    }

    @Test
    fun `an update that is already installed is dropped, not installed again`() = runBlocking {
        ready()
        val installed = UpdateInstaller(context, preferences, notifications, control, version.code, lock) { false }

        installed.installWhenIdle()

        assertEquals(InstallStart.NOTHING_READY, installed.install(byUser = true))
        assertTrue(sessions.isEmpty())
        assertNull(preferences.ready.first())
        assertFalse(apk.exists())
    }

    @Test
    fun `withdrawing removes the notification and the waiting session`() = runBlocking {
        ready()
        installer.install(byUser = true)
        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version)

        installer.withdraw()

        assertTrue(shown.isEmpty())
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `a dev update is not installed once Stable is chosen`() = runBlocking {
        val dev = ReleaseVersion(0, 3, 0, 1)
        preferences.setReady(ReadyUpdate(dev, apk))
        preferences.setChannel(ReleaseChannel.STABLE)

        assertEquals(InstallStart.NOTHING_READY, installer.install(byUser = true))

        assertTrue(sessions.isEmpty())
        assertNull(preferences.ready.first())
    }

    @Test
    fun `with automatic updates off, nothing installs on its own`() = runBlocking {
        ready()
        preferences.setAutomatic(false)

        installer.installWhenIdle()

        assertTrue(sessions.isEmpty())
        assertEquals(InstallStart.STARTED, installer.install(byUser = true))
    }

    @Test
    fun `not allowed to install apps`() = runBlocking {
        ready()
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)

        assertEquals(InstallStart.NOT_ALLOWED, installer.install(byUser = true))

        assertTrue(sessions.isEmpty())
        val notification = shown.single()
        assertEquals("Kombu 0.3.0 is ready", shadowOf(notification).contentTitle)
        assertEquals("Allow Kombu to install apps so that it can update itself.", shadowOf(notification).contentText)
        val setting = shadowOf(notification.contentIntent).savedIntent
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, setting.action)
        assertEquals("package:${context.packageName}", setting.dataString)
    }

    @Test
    fun `a confirmation becomes a notification that opens it`() = runBlocking {
        ready()
        val confirmation = Intent("android.content.pm.action.CONFIRM_INSTALL")

        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirmation, version)

        val notification = shown.single()
        assertEquals("Tap to install the update.", shadowOf(notification).contentText)
        assertEquals(
            "android.content.pm.action.CONFIRM_INSTALL",
            shadowOf(notification.contentIntent).savedIntent.action,
        )
        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
    }

    @Test
    fun `after install now, the confirmation opens at once and the notification stays as a fallback`() = runBlocking {
        ready()
        onScreen = true
        val confirmation = Intent("android.content.pm.action.CONFIRM_INSTALL")

        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirmation, version, byUser = true)

        assertEquals(listOf(confirmation), opened)
        assertEquals(1, shown.size)
        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
    }

    @Test
    fun `no notification without the permission`() = runBlocking {
        ready()
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version)

        assertTrue(shown.isEmpty())
    }

    @Test
    fun `success clears the update`() = runBlocking {
        ready()
        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version)

        results.handle(PackageInstaller.STATUS_SUCCESS, null, version)

        assertNull(preferences.ready.first())
        assertFalse(apk.exists())
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `a refused APK rejects its version`() = runBlocking {
        for (status in listOf(
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INVALID,
        )) {
            apk.writeText("apk")
            ready()

            results.handle(status, null, version)

            assertNull(preferences.ready.first())
            assertEquals(version, preferences.rejected.first())
            assertFalse(apk.exists())
        }
    }

    @Test
    fun `a late result of an older version leaves the ready update alone`() = runBlocking {
        ready()

        results.handle(PackageInstaller.STATUS_FAILURE_CONFLICT, null, ReleaseVersion(0, 2, 5))
        results.handle(PackageInstaller.STATUS_SUCCESS, null, ReleaseVersion(0, 2, 5))

        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
        assertNull(preferences.rejected.first())
        assertTrue(apk.exists())
    }

    @Test
    fun `a waiting confirmation is kept, the background brings its notification back, install now opens it`() =
        runBlocking {
            ready()
            installer.installWhenIdle()
            markCommitted()
            val first = sessions.single().sessionId
            val confirmation = Intent("android.content.pm.action.CONFIRM_INSTALL").putExtra("session", first)
            results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirmation, version, first)
            notifications.cancel()

            installer.installWhenIdle()
            assertEquals(listOf(first), sessions.map { it.sessionId })
            assertEquals(1, shown.size)

            assertEquals(InstallStart.STARTED, installer.install(byUser = true))
            assertEquals(listOf(first), sessions.map { it.sessionId })
            val opened = shadowOf(context as Application).nextStartedActivity
            assertEquals("android.content.pm.action.CONFIRM_INSTALL", opened.action)
            assertEquals(first, opened.getIntExtra("session", -1))
        }

    @Test
    fun `a session under way without a confirmation is left alone, also by install now`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId

        installer.installWhenIdle()
        assertEquals(InstallStart.UNDER_WAY, installer.install(byUser = true))

        // No second install of the same APK while the first one runs.
        assertEquals(listOf(first), sessions.map { it.sessionId })
    }

    @Test
    fun `install now starts over once a session without a confirmation is stale`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        preferences.setSession(first, made = madeAgo(UpdateInstaller.UNDER_WAY_MINUTES + 1))

        installer.install(byUser = true)

        val latest = sessions.single().sessionId
        assertTrue(latest != first)
        assertEquals(latest, preferences.session.first())
        results.handle(PackageInstaller.STATUS_FAILURE_ABORTED, null, version, first)
        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
    }

    @Test
    fun `moments after leaving, an attempt waits a minute as after leaving`() = runBlocking {
        ready()
        val left = UpdateInstaller(
            context,
            preferences,
            notifications,
            control,
            ReleaseVersion(0, 2, 0).code,
            lock,
            justLeft = { true },
        ) { false }

        left.installWhenIdle()

        assertEquals(listOf("installLater(1)", "retryInstall(15)"), control.calls)
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `a committed session whose confirmation got lost is replaced after a while`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        preferences.setSession(first, made = madeAgo(UpdateInstaller.UNDER_WAY_MINUTES + 1))

        installer.installWhenIdle()

        assertTrue(sessions.single().sessionId != first)
    }

    @Test
    fun `a kept confirmation of another version is not reused`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        preferences.setConfirmation(KeptConfirmation(first, ReleaseVersion(0, 2, 5), "intent:#Intent;end"))

        installer.install(byUser = true)

        assertTrue(sessions.single().sessionId != first)
    }

    @Test
    fun `a session from before a restart is aged by the clock`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        // Made just now by the time since boot of an earlier boot, but more than 30 minutes ago by the clock.
        val made = madeAgo(UpdateInstaller.UNDER_WAY_MINUTES + 1).copy(elapsed = now(context).elapsed, boot = BOOT - 1)
        preferences.setSession(first, made)

        installer.installWhenIdle()

        assertTrue(sessions.single().sessionId != first)
    }

    @Test
    fun `a session from before a restart and the clock set back since is aged by the time since this boot`() =
        runBlocking {
            ready()
            installer.installWhenIdle()
            markCommitted()
            val first = sessions.single().sessionId
            val made = now(context).let { it.copy(wall = it.wall + 24 * 60 * 60_000L, boot = BOOT - 1) }
            preferences.setSession(first, made)

            installer.installWhenIdle()
            assertEquals(listOf(first), sessions.map { it.sessionId })

            ShadowSystemClock.advanceBy(Duration.ofMinutes(UpdateInstaller.UNDER_WAY_MINUTES + 1))
            installer.installWhenIdle()
            assertTrue(sessions.single().sessionId != first)
        }

    @Test
    fun `without a boot count a session is aged by the clock`() = runBlocking {
        Settings.Global.putString(context.contentResolver, Settings.Global.BOOT_COUNT, null)
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        // The time since boot alone would say just now; without a boot count it cannot tell one boot from another.
        val made = madeAgo(UpdateInstaller.UNDER_WAY_MINUTES + 1).copy(elapsed = now(context).elapsed)
        preferences.setSession(first, made)

        installer.installWhenIdle()

        assertEquals(SessionTime.UNKNOWN_BOOT, made.boot)
        assertTrue(sessions.single().sessionId != first)
    }

    @Test
    fun `a change of the clock does not change a session's age within a boot`() = runBlocking {
        ready()
        installer.installWhenIdle()
        markCommitted()
        val first = sessions.single().sessionId
        // The wall clock says a day ago, but the time since boot says now: the session is still under way.
        val made = now(context).let { it.copy(wall = it.wall - 24 * 60 * 60_000L) }
        preferences.setSession(first, made)

        installer.installWhenIdle()

        assertEquals(listOf(first), sessions.map { it.sessionId })
    }

    @Test
    fun `a session that was never committed is replaced in the background`() = runBlocking {
        ready()
        val params = UpdateInstaller.sessionParams(context.packageName, 3)
        val leftover = context.packageManager.packageInstaller.createSession(params)
        preferences.setSession(leftover, now(context))

        installer.installWhenIdle()

        val latest = sessions.single().sessionId
        assertTrue(latest != leftover)
        assertEquals(latest, preferences.session.first())
    }

    @Test
    fun `a late confirmation of an ended session is ignored`() = runBlocking {
        ready()
        val ended = InstallResults(preferences, notifications, lock, sessionExists = { false })

        ended.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version, 7)

        assertTrue(shown.isEmpty())
        assertNull(preferences.confirmation.first())
    }

    @Test
    fun `only the confirmation of install now opens at once`() = runBlocking {
        ready()
        onScreen = true
        val confirmation = Intent("android.content.pm.action.CONFIRM_INSTALL")

        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, confirmation, version, byUser = false)

        assertTrue(opened.isEmpty())
        assertEquals(1, shown.size)
    }

    @Test
    fun `the notification goes once Kombu was replaced by the update, not by an older version`() = runBlocking {
        ready()
        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version)

        results.replaced(installedCode = ReleaseVersion(0, 2, 1).code)
        assertEquals(1, shown.size)

        results.replaced(installedCode = version.code)
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `an aborted install keeps the update for the next attempt`() = runBlocking {
        ready()
        results.handle(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"), version)

        results.handle(PackageInstaller.STATUS_FAILURE_ABORTED, null, version)
        assertTrue(shown.isEmpty())
        results.handle(PackageInstaller.STATUS_FAILURE_STORAGE, null, version)

        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
        assertNull(preferences.rejected.first())
    }

    @Test
    fun `a failing install records an entry with area updates`() = runBlocking {
        ready()
        apk.setReadable(false)

        assertEquals(InstallStart.FAILED, installer.install(byUser = true))

        val entry = errorLogStore(context).entries().single()
        assertEquals(Area.UPDATES, entry.area)
        assertEquals(listOf("java.io.FileNotFoundException"), (entry.kind as ErrorKind.Caught).classes)
        assertEquals(ReadyUpdate(version, apk), preferences.ready.first())
    }

    @Test
    fun `only release builds may install apps`() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()

        assertEquals(BuildConfig.UPDATER, Manifest.permission.REQUEST_INSTALL_PACKAGES in requested)
        assertEquals(BuildConfig.UPDATER, "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION" in requested)
    }

    private companion object {
        /** The boot count the tests run in. */
        const val BOOT = 7

        /** `PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED`. */
        const val USER_ACTION_NOT_REQUIRED = 2

        @Suppress("UNCHECKED_CAST") // The framework field has the type the test names.
        fun <T> PackageInstaller.SessionParams.field(name: String): T =
            PackageInstaller.SessionParams::class.java.getField(name).get(this) as T
    }
}
