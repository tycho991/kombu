package io.github.tycho991.kombu.githubclient

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.concurrent.TimeUnit

/** Task 2.3 of in-app-bug-reporter: the repository, the user and creating issues against a local stand-in. */
class IssuesTest {
    private val server = MockWebServer()
    private lateinit var client: GitHubClient

    @BeforeEach
    fun start() {
        server.start()
        client = GitHubClient(
            OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build(),
            webBase = server.url("/web/"),
            apiBase = server.url("/"),
        )
    }

    @AfterEach
    fun stop() {
        server.close()
    }

    private fun answer(code: Int, body: String = "{}") = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )

    private suspend fun create() = client.createIssue("ghu_abc", "owner/kombu", "List jumps", "Body\n\nmore")

    @Test
    fun `the repository ID without signing in`() = runTest {
        answer(200, """{"id":1296269,"full_name":"owner/kombu"}""")

        assertEquals(LookupResult.Found(1_296_269L), client.repositoryId("owner/kombu"))
        val request = server.takeRequest()
        assertEquals("/repos/owner/kombu", request.url.encodedPath)
        assertNull(request.headers["Authorization"])
        assertEquals("2022-11-28", request.headers["X-GitHub-Api-Version"])
    }

    @Test
    fun `a missing repository or no network`() = runTest {
        answer(404)
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())
        answer(200, "[]")

        repeat(3) { assertEquals(LookupResult.Unreachable, client.repositoryId("owner/kombu")) }
    }

    @Test
    fun `the user's login`() = runTest {
        answer(200, """{"login":"octocat","id":1}""")
        answer(401)

        assertEquals(LookupResult.Found("octocat"), client.login("ghu_abc"))
        assertEquals("Bearer ghu_abc", server.takeRequest().headers["Authorization"])
        assertEquals(LookupResult.Unauthorized, client.login("ghu_old"))
    }

    @Test
    fun `an issue is created with only a title and a text`() = runTest {
        answer(201, """{"number":1347,"html_url":"https://github.com/owner/kombu/issues/1347","state":"open"}""")

        assertEquals(IssueResult.Created(1347, "https://github.com/owner/kombu/issues/1347"), create())
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/repos/owner/kombu/issues", request.url.encodedPath)
        assertEquals("Bearer ghu_abc", request.headers["Authorization"])
        assertEquals("application/vnd.github+json", request.headers["Accept"])
        assertEquals("2022-11-28", request.headers["X-GitHub-Api-Version"])
        assertEquals("Kombu", request.headers["User-Agent"])
        val sent = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals(setOf("title", "body"), sent.keys)
        assertEquals("List jumps", sent.getValue("title").jsonPrimitive.content)
        assertEquals("Body\n\nmore", sent.getValue("body").jsonPrimitive.content)
    }

    @ParameterizedTest
    @CsvSource(
        "401, Unauthorized",
        "403, Refused",
        "404, Refused",
        "410, IssuesDisabled",
        "422, Refused",
        "500, Unreachable",
        "503, Unreachable",
    )
    fun `GitHub's answers`(code: Int, outcome: String) = runTest {
        answer(code, """{"message":"x"}""")

        assertEquals(outcome, create()::class.simpleName)
    }

    @Test
    fun `an unreadable answer`() = runTest {
        answer(201, """{"number":"many"}""")

        assertEquals(IssueResult.Unreachable, create())
    }

    @Test
    fun `a timeout or a broken connection is no network`() = runTest {
        server.enqueue(MockResponse.Builder().code(201).headersDelay(2, TimeUnit.SECONDS).build())
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

        assertEquals(IssueResult.Offline, create())
        assertEquals(IssueResult.Offline, create())
    }
}
