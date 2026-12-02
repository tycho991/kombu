package io.github.tycho991.kombu.releaseclient

import io.github.tycho991.kombu.releaseclient.ReleaseClientTest.Companion.sha256
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Task 3.3 of app-updates: downloading an APK with its size and digest checked, and nothing left on failure. */
class DownloadTest {
    private val server = MockWebServer()
    private val client = ReleaseClient(OkHttpClient(), "owner/kombu")
    private val bytes = ByteArray(200_000) { (it % 251).toByte() }

    @TempDir
    lateinit var dir: File

    private val target get() = File(dir, "kombu-0.3.0.apk")
    private val partial get() = File(dir, "kombu-0.3.0.apk.part")

    @BeforeEach
    fun start() {
        server.start()
    }

    @AfterEach
    fun stop() {
        server.close()
    }

    @Test
    fun `no room for the download is a storage failure, without asking the server`() = runTest {
        // Larger than any disk: free space read here could grow before the client reads it, as on a busy runner.
        val tooBig = apk(size = Long.MAX_VALUE)

        assertEquals(DownloadResult.Failed(ReleaseFailure.STORAGE), client.download(tooBig, target))

        assertEquals(0, server.requestCount)
        assertNothingLeft()
    }

    @Test
    fun `a missing directory has no room`() = runTest {
        val missing = File(dir, "missing/kombu-0.3.0.apk")

        assertEquals(DownloadResult.Failed(ReleaseFailure.STORAGE), client.download(apk(), missing))
    }

    @Test
    fun `a matching download`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

        assertEquals(DownloadResult.Downloaded, client.download(apk(), target))

        assertArrayEquals(bytes, target.readBytes())
        assertFalse(partial.exists())
        assertEquals("Kombu", server.takeRequest().headers["User-Agent"])
    }

    @Test
    fun `a match after a redirect replaces an older file`() = runTest {
        target.writeText("old")
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", server.url("/storage/apk")).build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

        assertEquals(DownloadResult.Downloaded, client.download(apk(), target))

        assertArrayEquals(bytes, target.readBytes())
    }

    @Test
    fun `a wrong digest`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

        assertEquals(DownloadResult.Mismatch, client.download(apk(sha256 = "f".repeat(64)), target))

        assertNothingLeft()
    }

    @Test
    fun `a wrong size`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

        assertEquals(DownloadResult.Mismatch, client.download(apk(size = bytes.size - 1L), target))
        assertEquals(DownloadResult.Mismatch, client.download(apk(size = bytes.size + 1L), target))

        assertNothingLeft()
    }

    @Test
    fun `a truncated body`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .body(Buffer().write(bytes))
                .onResponseBody(SocketEffect.ShutdownConnection)
                .build(),
        )

        val result = client.download(apk(), target)

        assertEquals(true, result == DownloadResult.Mismatch || result == DownloadResult.Failed(ReleaseFailure.NETWORK))
        assertNothingLeft()
    }

    @Test
    fun `a server error`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())

        assertEquals(DownloadResult.Failed(ReleaseFailure.SERVER), client.download(apk(), target))

        assertNothingLeft()
    }

    @Test
    fun `an address that is not one`() = runTest {
        val result = client.download(apk().copy(url = "not a url"), target)

        assertEquals(DownloadResult.Failed(ReleaseFailure.SERVER), result)
    }

    @Test
    fun `a dropped connection`() = runTest {
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

        assertEquals(DownloadResult.Failed(ReleaseFailure.NETWORK), client.download(apk(), target))

        assertNothingLeft()
    }

    private fun apk(size: Long = bytes.size.toLong(), sha256: String = sha256(bytes)) =
        ReleaseApk("kombu-0.3.0.apk", server.url("/kombu-0.3.0.apk").toString(), size, sha256)

    private fun assertNothingLeft() {
        assertFalse(target.exists())
        assertFalse(partial.exists())
    }
}
