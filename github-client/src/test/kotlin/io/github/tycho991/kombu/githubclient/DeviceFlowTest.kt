package io.github.tycho991.kombu.githubclient

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Task 2.2 of in-app-bug-reporter: the device flow against a local stand-in for github.com, in virtual time. */
class DeviceFlowTest {
    private val server = MockWebServer()
    private lateinit var client: GitHubClient
    private var now = 1_000_000L
    private val waits = mutableListOf<Long>()
    private val code = CodeResult.Code("dev-code", "WDJB-MJHT", "https://github.com/login/device", 900, 5)

    @BeforeEach
    fun start() {
        server.start()
        client = GitHubClient(OkHttpClient(), webBase = server.url("/"), apiBase = server.url("/api/"))
    }

    @AfterEach
    fun stop() {
        server.close()
    }

    private suspend fun await(repositoryId: Long? = 42, cancelled: () -> Boolean = { false }) = client.awaitToken(
        "client-1",
        code,
        repositoryId,
        clock = { now },
        delay = {
            waits += it
            now += it
        },
        cancelled = cancelled,
    )

    private fun answer(body: String) = server.enqueue(
        MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build(),
    )

    @Test
    fun `a device code`() = runTest {
        answer(
            """{"device_code":"dev-code","user_code":"WDJB-MJHT",""" +
                """"verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""",
        )

        assertEquals(code, client.requestCode("client-1"))
        val request = server.takeRequest()
        assertEquals("/login/device/code", request.url.encodedPath)
        assertEquals("POST", request.method)
        assertEquals("client_id=client-1", request.body?.utf8())
        assertEquals("application/json", request.headers["Accept"])
        assertEquals("Kombu", request.headers["User-Agent"])
    }

    @Test
    fun `a refused, broken or unreachable device code request`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(MockResponse.Builder().code(500).build())
        answer("""{"nothing": true}""")
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

        assertEquals(CodeResult.Refused, client.requestCode("client-1"))
        assertEquals(CodeResult.Unreachable, client.requestCode("client-1"))
        assertEquals(CodeResult.Unreachable, client.requestCode("client-1"))
        assertEquals(CodeResult.Unreachable, client.requestCode("client-1"))
    }

    @Test
    fun `pending twice, then a token with expiration`() = runTest {
        answer("""{"error":"authorization_pending"}""")
        answer("""{"error":"authorization_pending"}""")
        answer(
            """{"access_token":"ghu_abc","expires_in":28800,"refresh_token":"ghr_def",""" +
                """"refresh_token_expires_in":15897600,"token_type":"bearer","scope":""}""",
        )

        val result = await()

        assertEquals(listOf(5_000L, 5_000L, 5_000L), waits)
        assertEquals(
            TokenResult.Signed(
                GitHubToken("ghu_abc", now + 28_800_000, "ghr_def", now + 15_897_600_000),
            ),
            result,
        )
        val poll = server.takeRequest()
        assertEquals("/login/oauth/access_token", poll.url.encodedPath)
        assertEquals(
            "client_id=client-1&device_code=dev-code" +
                "&grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code&repository_id=42",
            poll.body?.utf8(),
        )
    }

    @Test
    fun `a token without expiration, and without a repository`() = runTest {
        answer("""{"access_token":"ghu_abc","token_type":"bearer"}""")

        assertEquals(TokenResult.Signed(GitHubToken("ghu_abc")), await(repositoryId = null))
        assertFalse("repository_id" in server.takeRequest().body!!.utf8())
    }

    @Test
    fun `slow down raises the interval, with and without an interval in the answer`() = runTest {
        answer("""{"error":"slow_down","interval":12}""")
        answer("""{"error":"slow_down"}""")
        answer("""{"access_token":"ghu_abc"}""")

        await()

        assertEquals(listOf(5_000L, 12_000L, 17_000L), waits)
    }

    @ParameterizedTest
    @ValueSource(strings = ["expired_token", "token_expired", "bad_verification_code", "incorrect_device_code"])
    fun `an expired code`(error: String) = runTest {
        answer("""{"error":"$error"}""")

        assertEquals(TokenResult.Expired, await())
    }

    @Test
    fun `access denied`() = runTest {
        answer("""{"error":"access_denied"}""")

        assertEquals(TokenResult.Denied, await())
    }

    @ParameterizedTest
    @ValueSource(strings = ["device_flow_disabled", "incorrect_client_credentials", "unsupported_grant_type", "new"])
    fun `a configuration error is refused`(error: String) = runTest {
        answer("""{"error":"$error"}""")

        assertEquals(TokenResult.Refused, await())
    }

    @Test
    fun `the code runs out without an answer`() = runTest {
        repeat(200) { answer("""{"error":"authorization_pending"}""") }

        assertEquals(TokenResult.Expired, await())
        assertEquals(180, waits.size)
        assertTrue(waits.sum() >= 900_000)
    }

    @Test
    fun `cancelling stops the polling`() = runTest {
        answer("""{"error":"authorization_pending"}""")
        var asked = 0

        assertEquals(TokenResult.Cancelled, await(cancelled = { asked++ >= 3 }))
        assertEquals(1, server.requestCount)
        assertEquals(TokenResult.Cancelled, await(cancelled = { true }))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a broken connection, a server error or a rate limit while polling does not end the sign-in`() = runTest {
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())
        server.enqueue(MockResponse.Builder().code(502).build())
        server.enqueue(MockResponse.Builder().code(429).build())
        // OkHttp itself repeats a request after one 408, so it takes two to reach Kombu.
        repeat(2) { server.enqueue(MockResponse.Builder().code(408).build()) }
        answer("""{"error":"authorization_pending"}""")
        answer("""{"access_token":"ghu_x"}""")

        assertEquals(TokenResult.Signed(GitHubToken("ghu_x")), await())
        // The interval of 5 s doubles after each failed poll, up to 15 s, and falls back after the next answer.
        assertEquals(listOf(5_000L, 10_000L, 15_000L, 15_000L, 15_000L, 5_000L), waits)
    }

    @Test
    fun `polls that keep failing go on until the code runs out, which is unreachable`() = runTest {
        repeat(100) { server.enqueue(MockResponse.Builder().code(503).build()) }

        assertEquals(TokenResult.Unreachable, await())
        assertTrue(now - 1_000_000L >= 900_000L)
        assertTrue(waits.drop(2).all { it == 15_000L })
    }

    @Test
    fun `a code that runs out while the last poll failed is unreachable, not expired`() = runTest {
        val short = code.copy(expiresInSeconds = 30)
        repeat(10) { server.enqueue(MockResponse.Builder().code(503).build()) }

        assertEquals(
            TokenResult.Unreachable,
            client.awaitToken("client-1", short, 42, clock = { now }, delay = { now += it }),
        )
    }

    @Test
    fun `an expired answer right after a lost one is unreachable, since the lost poll may have used the code`() =
        runTest {
            for (error in listOf("bad_verification_code", "incorrect_device_code")) {
                server.enqueue(MockResponse.Builder().code(503).build())
                answer("""{"error":"$error"}""")

                assertEquals(TokenResult.Unreachable, await(), error)
            }
        }

    @Test
    fun `an answer that is not GitHub's JSON ends the sign-in at once`() = runTest {
        answer("<html>Sign in to the hotel network</html>")

        assertEquals(TokenResult.Unreachable, await())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `polls wait at least five seconds even when GitHub asks for no interval`() = runTest {
        answer("""{"error":"authorization_pending"}""")
        server.enqueue(MockResponse.Builder().code(503).build())
        answer("""{"access_token":"ghu_x"}""")

        client.awaitToken("client-1", code.copy(intervalSeconds = 0), 42, clock = { now }, delay = {
            waits += it
            now += it
        })

        assertEquals(listOf(5_000L, 5_000L, 10_000L), waits)
    }

    @Test
    fun `a client error while polling is refused`() = runTest {
        server.enqueue(MockResponse.Builder().code(400).build())

        assertEquals(TokenResult.Refused, await())
    }

    @Test
    fun `a refresh`() = runTest {
        answer("""{"access_token":"ghu_new","expires_in":28800,"refresh_token":"ghr_new"}""")

        val result = client.refresh("client-1", "ghr_old", clock = { now })

        assertEquals(RefreshResult.Renewed(GitHubToken("ghu_new", now + 28_800_000, "ghr_new")), result)
        assertEquals(
            "client_id=client-1&grant_type=refresh_token&refresh_token=ghr_old",
            server.takeRequest().body?.utf8(),
        )
    }

    @Test
    fun `a refused or unreachable refresh`() = runTest {
        answer("""{"error":"bad_refresh_token"}""")
        answer("""{"error":"authorization_pending"}""")
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

        assertEquals(RefreshResult.Refused, client.refresh("client-1", "ghr_old"))
        assertEquals(RefreshResult.Refused, client.refresh("client-1", "ghr_old"))
        assertEquals(RefreshResult.Unreachable, client.refresh("client-1", "ghr_old"))
    }

    @Test
    fun `tokens and the device code never show in their text`() {
        val token = GitHubToken("ghu_secret", 1, "ghr_secret", 2)

        assertFalse("secret" in token.toString())
        assertFalse("secret" in TokenResult.Signed(token).toString())
        assertFalse("dev-code" in code.toString())
        assertNull(GitHubToken("x").refreshToken)
    }
}
