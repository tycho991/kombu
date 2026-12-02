package io.github.tycho991.kombu.update

import io.github.tycho991.kombu.releaseclient.DownloadResult
import io.github.tycho991.kombu.releaseclient.LatestRelease
import io.github.tycho991.kombu.releaseclient.ReleaseApk
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseFailure
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Task 4.3 of app-updates: one look for an update on either channel (design D4, steps 1–3). */
class UpdateCheckTest {
    private val directory: File = Files.createTempDirectory("check").toFile()
    private val downloads = File(directory, "updates")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = updatePreferences(directory, scope)
    private val releases = FakeReleases()

    /** Installed: 0.2.0. */
    private fun check(installed: String = "0.2.0") =
        UpdateCheck(releases, preferences, downloads, ReleaseVersion.parse(installed)!!.code, Mutex())

    @After
    fun close() {
        scope.cancel()
        directory.deleteRecursively()
    }

    @Test
    fun `overlapping checks run one after the other and download once`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var downloads = 0
        val slow = object : Releases by releases {
            override suspend fun download(apk: ReleaseApk, target: File): DownloadResult {
                downloads++
                gate.await()
                return releases.download(apk, target)
            }
        }
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        val check = UpdateCheck(
            slow,
            preferences,
            this@UpdateCheckTest.downloads,
            ReleaseVersion(0, 2, 0).code,
            Mutex(),
        )

        val first = async(Dispatchers.IO) { check.run(manual = false) }
        val second = async(Dispatchers.IO) { check.run(manual = true) }
        Thread.sleep(100)
        gate.complete(Unit)

        val ready = CheckOutcome.Ready(ReleaseVersion(0, 3, 0))
        assertEquals(listOf(ready, ready), listOf(first.await(), second.await()))
        assertEquals(1, downloads)
        assertEquals("apk", preferences.ready.first()!!.file.readText())
    }

    @Test
    fun `choosing Stable during a dev download drops it and looks again on Stable`() = runBlocking {
        preferences.setChannel(ReleaseChannel.DEV)
        releases.latest[ReleaseChannel.DEV] = available("0.3.0-dev.1")
        val switching = object : Releases by releases {
            override suspend fun download(apk: ReleaseApk, target: File): DownloadResult {
                preferences.setChannel(ReleaseChannel.STABLE)
                return releases.download(apk, target)
            }
        }

        releases.latest[ReleaseChannel.STABLE] = available("0.2.1")

        val outcome = UpdateCheck(
            switching,
            preferences,
            downloads,
            ReleaseVersion(0, 2, 0).code,
            Mutex(),
        ).run(manual = true)

        // The dev download is dropped, and the check looks again on Stable.
        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 2, 1)), outcome)
        assertEquals(ReleaseVersion(0, 2, 1), preferences.ready.first()!!.version)
        assertEquals(listOf("kombu-0.2.1.apk"), downloads.list().orEmpty().toList())
    }

    @Test
    fun `an automatic look again on Stable still skips the rejected version`() = runBlocking {
        preferences.setChannel(ReleaseChannel.DEV)
        preferences.reject(ReleaseVersion(0, 2, 1))
        releases.latest[ReleaseChannel.DEV] = available("0.3.0-dev.1")
        releases.latest[ReleaseChannel.STABLE] = available("0.2.1")
        val switching = object : Releases by releases {
            override suspend fun download(apk: ReleaseApk, target: File): DownloadResult {
                preferences.setChannel(ReleaseChannel.STABLE)
                return releases.download(apk, target)
            }
        }

        val outcome = UpdateCheck(
            switching,
            preferences,
            downloads,
            ReleaseVersion(0, 2, 0).code,
            Mutex(),
        ).run(manual = false)

        assertEquals(CheckOutcome.UpToDate, outcome)
        assertNull(preferences.ready.first())
        assertEquals(emptyList<String>(), downloads.list().orEmpty().toList())
    }

    @Test
    fun `a ready dev update is not downloaded again after choosing Stable`() = runBlocking {
        preferences.setChannel(ReleaseChannel.DEV)
        releases.latest[ReleaseChannel.DEV] = available("0.3.0-dev.1")
        check().run(manual = false)
        releases.downloaded.clear()
        val switching = object : Releases by releases {
            override suspend fun latest(channel: ReleaseChannel): LatestRelease =
                releases.latest(channel).also { preferences.setChannel(ReleaseChannel.STABLE) }
        }

        val outcome = UpdateCheck(switching, preferences, downloads, ReleaseVersion(0, 2, 0).code, Mutex())
            .run(manual = true)

        assertEquals(CheckOutcome.UpToDate, outcome)
        assertEquals(emptyList<String>(), releases.downloaded)
        assertNull(preferences.ready.first())
    }

    @Test
    fun `a rejected version retried by hand stays ready on the next automatic check`() = runBlocking {
        preferences.reject(ReleaseVersion(0, 3, 0))
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        check().run(manual = true)

        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0)), check().run(manual = false))
        assertNull(preferences.rejected.first())
    }

    @Test
    fun `a release without its APK yet keeps the ready update`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        check().run(manual = false)

        releases.latest[ReleaseChannel.STABLE] = LatestRelease.NoRelease

        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0)), check().run(manual = false))
        assertEquals(ReleaseVersion(0, 3, 0), preferences.ready.first()!!.version)
    }

    @Test
    fun `replacing a ready update takes back what is under way for it`() = runBlocking {
        var withdrawn = 0
        val check = UpdateCheck(releases, preferences, downloads, ReleaseVersion(0, 2, 0).code, Mutex()) { withdrawn++ }
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        check.run(manual = false)
        assertEquals(0, withdrawn)

        releases.latest[ReleaseChannel.STABLE] = available("0.3.1")
        check.run(manual = false)

        assertEquals(1, withdrawn)
    }

    @Test
    fun `a newer stable release is downloaded and ready`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")

        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0)), check().run(manual = false))

        assertEquals(
            ReadyUpdate(ReleaseVersion(0, 3, 0), File(downloads, "kombu-0.3.0.apk")),
            preferences.ready.first(),
        )
        assertEquals(listOf(ReleaseChannel.STABLE), releases.asked)
    }

    @Test
    fun `same or older versions are no update`() = runBlocking {
        for (text in listOf("0.2.0", "0.1.0", "0.2.0-dev.5")) {
            releases.latest[ReleaseChannel.STABLE] = available(text)
            assertEquals(CheckOutcome.UpToDate, check().run(manual = false))
        }
        assertEquals(emptyList<String>(), releases.downloaded)
    }

    @Test
    fun `the dev channel`() = runBlocking {
        preferences.setChannel(ReleaseChannel.DEV)
        releases.latest[ReleaseChannel.DEV] = available("0.3.0-dev.1")

        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0, 1)), check().run(manual = false))
        assertEquals(listOf(ReleaseChannel.DEV), releases.asked)
    }

    @Test
    fun `back to stable waits while the installed dev version is newer`() = runBlocking {
        preferences.setReady(ReadyUpdate(ReleaseVersion(0, 3, 0, 2), File(downloads.apply { mkdirs() }, "old.apk")))
        File(downloads, "old.apk").writeText("apk")
        releases.latest[ReleaseChannel.STABLE] = available("0.2.0")

        assertEquals(CheckOutcome.UpToDate, check(installed = "0.3.0-dev.1").run(manual = false))

        assertNull(preferences.ready.first())
        assertFalse(File(downloads, "old.apk").exists())
    }

    @Test
    fun `a rejected version is skipped on automatic checks only`() = runBlocking {
        preferences.reject(ReleaseVersion(0, 3, 0))
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")

        assertEquals(CheckOutcome.UpToDate, check().run(manual = false))
        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0)), check().run(manual = true))
    }

    @Test
    fun `a ready file is reused and older files are deleted`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        check().run(manual = false)
        File(downloads, "kombu-0.2.5.apk").writeText("old")

        assertEquals(CheckOutcome.Ready(ReleaseVersion(0, 3, 0)), check().run(manual = false))
        assertEquals(1, releases.downloaded.size)

        releases.latest[ReleaseChannel.STABLE] = available("0.4.0")
        check().run(manual = false)

        assertEquals(listOf("kombu-0.4.0.apk"), downloads.list()!!.toList())
    }

    @Test
    fun `a ready entry whose file is gone downloads again`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        check().run(manual = false)
        File(downloads, "kombu-0.3.0.apk").delete()

        check().run(manual = false)

        assertEquals(2, releases.downloaded.size)
    }

    @Test
    fun `a damaged download keeps nothing`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        releases.download = DownloadResult.Mismatch

        assertEquals(CheckOutcome.Failed(CheckFailure.DAMAGED), check().run(manual = false))
        assertNull(preferences.ready.first())
    }

    @Test
    fun `failures are reported with their reason`() = runBlocking {
        releases.latest[ReleaseChannel.STABLE] = LatestRelease.Failed(ReleaseFailure.LIMITED)
        assertEquals(CheckOutcome.Failed(CheckFailure.LIMITED), check().run(manual = false))

        releases.latest[ReleaseChannel.STABLE] = LatestRelease.Failed(ReleaseFailure.SERVER)
        assertEquals(CheckOutcome.Failed(CheckFailure.SERVER), check().run(manual = false))

        releases.latest[ReleaseChannel.STABLE] = available("0.3.0")
        releases.download = DownloadResult.Failed(ReleaseFailure.NETWORK)
        assertEquals(CheckOutcome.Failed(CheckFailure.NETWORK), check().run(manual = false))
    }

    @Test
    fun `no release at all`() = runBlocking {
        assertEquals(CheckOutcome.UpToDate, check().run(manual = false))
    }
}
