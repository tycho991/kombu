package io.github.tycho991.kombu.releaseclient

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.security.MessageDigest

/** Task 3.2 of app-updates: `latest` on both channels against a local stand-in for the GitHub API. */
class ReleaseClientTest {
    private val server = MockWebServer()
    private lateinit var client: ReleaseClient

    @BeforeEach
    fun start() {
        server.start()
        client = ReleaseClient(OkHttpClient(), "owner/kombu", server.url("/"))
    }

    @AfterEach
    fun stop() {
        server.close()
    }

    @Nested
    inner class Stable {
        @Test
        fun `the latest release with its APK`() = runTest {
            server.enqueue(json(release("v0.3.0", digest = "sha256:" + "AB".repeat(32))))

            val latest = client.latest(ReleaseChannel.STABLE)

            assertEquals(
                LatestRelease.Available(
                    ReleaseVersion(0, 3, 0),
                    ReleaseApk("kombu-0.3.0.apk", "https://example.org/kombu-0.3.0.apk", 42, "ab".repeat(32)),
                ),
                latest,
            )
            val request = server.takeRequest()
            assertEquals("/repos/owner/kombu/releases/latest", request.url.encodedPath)
            assertEquals("application/vnd.github+json", request.headers["Accept"])
            assertEquals("2022-11-28", request.headers["X-GitHub-Api-Version"])
            assertEquals("Kombu", request.headers["User-Agent"])
            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Cookie"])
        }

        @Test
        fun `a pre-release or dev tag is no stable release`() = runTest {
            server.enqueue(json(release("v0.3.0", prerelease = true)))
            server.enqueue(json(release("v0.3.0-dev.1")))
            server.enqueue(json(release("v0.3.0", draft = true)))

            repeat(3) { assertEquals(LatestRelease.NoRelease, client.latest(ReleaseChannel.STABLE)) }
        }

        @Test
        fun `no release yet`() = runTest {
            server.enqueue(MockResponse.Builder().code(404).body("""{"message":"Not Found"}""").build())

            assertEquals(LatestRelease.NoRelease, client.latest(ReleaseChannel.STABLE))
        }

        @Test
        fun `a tag that is not a version`() = runTest {
            server.enqueue(json(release("nightly")))

            assertEquals(LatestRelease.NoRelease, client.latest(ReleaseChannel.STABLE))
        }

        @Test
        fun `no APK or no digest`() = runTest {
            server.enqueue(json(release("v0.3.0", asset = "kombu-0.2.0.apk")))
            server.enqueue(json(release("v0.3.0", digest = null)))
            server.enqueue(json(release("v0.3.0", digest = "md5:abc")))
            server.enqueue(json(release("v0.3.0", digest = "sha256:1234")))
            server.enqueue(json("""{"tag_name":"v0.3.0"}"""))

            repeat(5) { assertEquals(LatestRelease.NoRelease, client.latest(ReleaseChannel.STABLE)) }
        }
    }

    @Nested
    inner class Dev {
        @Test
        fun `the highest version among releases and pre-releases`() = runTest {
            val list = listOf(
                release("v0.1.0"),
                release("v0.2.0-dev.2", prerelease = true),
                release("v0.2.0-dev.3", prerelease = true, draft = true),
                release("v0.2.0-dev.1", prerelease = true),
                release("not-a-version"),
            )
            server.enqueue(json(list.joinToString(",", "[", "]")))

            val latest = client.latest(ReleaseChannel.DEV) as LatestRelease.Available

            assertEquals(ReleaseVersion(0, 2, 0, 2), latest.version)
            assertEquals("kombu-0.2.0-dev.2.apk", latest.apk.name)
            val request = server.takeRequest()
            assertEquals("/repos/owner/kombu/releases", request.url.encodedPath)
            assertEquals("30", request.url.queryParameter("per_page"))
        }

        @Test
        fun `a stable release above the dev releases`() = runTest {
            server.enqueue(json("[${release("v0.2.0-dev.2", prerelease = true)},${release("v0.2.0")}]"))

            assertEquals(
                ReleaseVersion(0, 2, 0),
                (client.latest(ReleaseChannel.DEV) as LatestRelease.Available).version,
            )
        }

        @Test
        fun `a newer release without a usable APK does not hide an older one`() = runTest {
            val list = listOf(
                release("v0.3.0-dev.2", prerelease = true, digest = null),
                release("v0.3.0-dev.3", prerelease = true, asset = "other.apk"),
                release("v0.3.0-dev.1", prerelease = true),
            )
            server.enqueue(json(list.joinToString(",", "[", "]")))

            assertEquals(
                ReleaseVersion(0, 3, 0, 1),
                (client.latest(ReleaseChannel.DEV) as LatestRelease.Available).version,
            )
        }

        @Test
        fun `no releases`() = runTest {
            server.enqueue(json("[]"))

            assertEquals(LatestRelease.NoRelease, client.latest(ReleaseChannel.DEV))
        }
    }

    @Nested
    inner class Failures {
        @Test
        fun `rate limit`() = runTest {
            server.enqueue(MockResponse.Builder().code(403).addHeader("x-ratelimit-remaining", "0").build())
            server.enqueue(MockResponse.Builder().code(429).build())

            repeat(
                2,
            ) { assertEquals(LatestRelease.Failed(ReleaseFailure.LIMITED), client.latest(ReleaseChannel.STABLE)) }
        }

        @Test
        fun `other errors and answers that are not releases`() = runTest {
            server.enqueue(MockResponse.Builder().code(403).build())
            server.enqueue(MockResponse.Builder().code(500).build())
            server.enqueue(json("<html>"))
            server.enqueue(json("""{"tag_name":"v0.1.0","assets":[{"name":"kombu-0.1.0.apk"}]}"""))
            server.enqueue(json("{}"))

            repeat(
                5,
            ) { assertEquals(LatestRelease.Failed(ReleaseFailure.SERVER), client.latest(ReleaseChannel.STABLE)) }
        }

        @Test
        fun `a dropped connection`() = runTest {
            server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

            assertEquals(LatestRelease.Failed(ReleaseFailure.NETWORK), client.latest(ReleaseChannel.STABLE))
        }

        @Test
        fun `no server`() = runTest {
            val port = ServerSocket(0).use { it.localPort }
            val offline = ReleaseClient(OkHttpClient(), "owner/kombu", server.url("/").newBuilder().port(port).build())

            assertEquals(LatestRelease.Failed(ReleaseFailure.NETWORK), offline.latest(ReleaseChannel.DEV))
        }
    }

    private fun json(body: String) = MockResponse.Builder().addHeader(
        "Content-Type",
        "application/json",
    ).body(body).build()

    companion object {
        fun release(
            tag: String,
            prerelease: Boolean = false,
            draft: Boolean = false,
            asset: String = "kombu-${tag.removePrefix("v")}.apk",
            digest: String? = "sha256:" + "0".repeat(64),
        ): String {
            val digestField = digest?.let { ""","digest":"$it"""" } ?: ""
            return """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"assets":[""" +
                """{"name":"$asset","browser_download_url":"https://example.org/$asset","size":42$digestField}]}"""
        }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
