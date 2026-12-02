package io.github.tycho991.kombu.update

import androidx.datastore.preferences.core.booleanPreferencesKey
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Task 4.1 of app-updates: the updater's settings, their defaults and that they persist. */
class UpdatePreferencesTest {
    private val directory: File = Files.createTempDirectory("updates").toFile()
    private val scopes = mutableListOf<CoroutineScope>()

    private fun open(): UpdatePreferences =
        updatePreferences(directory, CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it })

    @After
    fun close() {
        scopes.forEach { it.cancel() }
        directory.deleteRecursively()
    }

    @Test
    fun defaults() = runBlocking {
        val preferences = open()

        assertTrue(preferences.automatic.first())
        assertEquals(ReleaseChannel.STABLE, preferences.channel.first())
        assertNull(preferences.ready.first())
        assertNull(preferences.rejected.first())
    }

    @Test
    fun `a session's age comes from the time since boot within a boot, else from the clock`() {
        val made = SessionTime(wall = 1_000_000, elapsed = 5_000, boot = 3)

        assertEquals(2_000L, made.age(SessionTime(wall = 0, elapsed = 7_000, boot = 3)))
        assertEquals(10_000L, made.age(SessionTime(wall = 1_010_000, elapsed = 1, boot = 4)))
        // The clock went back after a restart: the time since this boot surely passed.
        assertEquals(1L, made.age(SessionTime(wall = 900_000, elapsed = 1, boot = 4)))
        // The clock went back after a restart, but not behind the session: still the time since this boot.
        assertEquals(7_200_000L, made.age(SessionTime(wall = 1_000_010, elapsed = 7_200_000, boot = 4)))
    }

    @Test
    fun `without a readable boot count, or with time since boot going back, the age comes from the clock`() {
        val unknown = SessionTime.UNKNOWN_BOOT
        val made = SessionTime(wall = 1_000_000, elapsed = 5_000, boot = unknown)

        assertEquals(10_000L, made.age(SessionTime(wall = 1_010_000, elapsed = 7_000, boot = unknown)))
        assertEquals(10_000L, SessionTime(1_000_000, 5_000, 3).age(SessionTime(1_010_000, 1_000, 3)))
    }

    @Test
    fun `when the clock went back without a boot count, the age is the time that surely passed`() {
        val made = SessionTime(wall = 1_000_000, elapsed = 5_000, boot = SessionTime.UNKNOWN_BOOT)

        // Maybe the same boot: the time since the session.
        assertEquals(2_000L, made.age(SessionTime(wall = 0, elapsed = 7_000, boot = SessionTime.UNKNOWN_BOOT)))
        // Less time since boot than when it was made: another boot, so the time since this boot.
        assertEquals(3_000L, made.age(SessionTime(wall = 0, elapsed = 3_000, boot = SessionTime.UNKNOWN_BOOT)))
    }

    @Test
    fun `a damaged store starts over with automatic updates off`() {
        assertEquals(false, UpdatePreferences.AFTER_DAMAGE[booleanPreferencesKey("automatic")])
    }

    @Test
    fun `settings and state persist`() = runBlocking {
        val first = open()
        first.setAutomatic(false)
        first.setChannel(ReleaseChannel.DEV)
        first.setReady(ReadyUpdate(ReleaseVersion(0, 2, 0, 1), File("/x/kombu-0.2.0-dev.1.apk")))
        // Joined, not only cancelled: DataStore allows a second instance for the file once the first has stopped.
        scopes.removeFirst().coroutineContext.job.cancelAndJoin()

        val second = open()

        assertEquals(false, second.automatic.first())
        assertEquals(ReleaseChannel.DEV, second.channel.first())
        assertEquals(ReadyUpdate(ReleaseVersion(0, 2, 0, 1), File("/x/kombu-0.2.0-dev.1.apk")), second.ready.first())
    }

    @Test
    fun `clearing and rejecting the ready update`() = runBlocking {
        val preferences = open()
        val ready = ReadyUpdate(ReleaseVersion(0, 3, 0), File("a.apk"))
        preferences.setReady(ready)
        preferences.clearReady()
        assertNull(preferences.ready.first())

        preferences.setReady(ready)
        preferences.reject(ready.version)

        assertNull(preferences.ready.first())
        assertEquals(ReleaseVersion(0, 3, 0), preferences.rejected.first())
    }

    @Test
    fun `the version change is told once and not on a first start`() = runBlocking {
        val preferences = open()

        assertNull(preferences.takeVersionChange("0.2.0"))
        assertNull(preferences.takeVersionChange("0.2.0"))
        assertEquals("0.3.0", preferences.takeVersionChange("0.3.0"))
        assertNull(preferences.takeVersionChange("0.3.0"))
    }
}
