package io.github.tycho991.kombu.cookbookclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/**
 * Task 2.1 of recipe-from-link: [CookbookClient.importRecipe] (spec recipe-import "Import through Cookbook", design
 * D5). The answers are shaped like those of Cookbook 0.10.3 and 0.11.12; the recipe is invented.
 */
class CookbookImportTest {
    private val server = MockWebServer()
    private val client = CookbookClient(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
    private lateinit var credentials: NextcloudCredentials
    private val link = "https://example.org/rezepte/linsensuppe"

    @BeforeEach
    fun startServer() {
        server.start()
        credentials = NextcloudCredentials(ServerAddress.of(server.url("/nextcloud")), "alex", "app-password")
    }

    @AfterEach
    fun stopServer() {
        server.close()
    }

    private fun enqueue(code: Int, body: String) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    @Test
    fun `the request posts the link as JSON with the credentials`() = runTest {
        enqueue(200, """{"id":"77","name":"Linsensuppe"}""")

        client.importRecipe(credentials, link)
        val request = server.takeRequest()

        assertEquals("POST", request.method)
        assertEquals("/nextcloud/index.php/apps/cookbook/api/v1/import", request.url.encodedPath)
        assertEquals(credentials.authorizationHeader(), request.headers["Authorization"])
        assertEquals("application/json; charset=utf-8", request.headers["Content-Type"])
        assertEquals(
            JsonObject(mapOf("url" to JsonPrimitive(link))),
            Json.parseToJsonElement(checkNotNull(request.body).utf8()),
        )
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            """{"id":"77","name":"Linsensuppe"}|77""",
            """{"id":77,"name":"Linsensuppe"}|77""",
        ],
    )
    fun `a stored recipe is imported with its id`(body: String, id: String) = runTest {
        enqueue(200, body)

        assertEquals(NextcloudResult.Success(ImportOutcome.Imported(id)), client.importRecipe(credentials, link))
    }

    @Test
    fun `an answer without an id is a server error`() = runTest {
        enqueue(200, """{"name":"Linsensuppe"}""")

        assertEquals(
            NextcloudResult.Failure(NextcloudError.ServerError(200)),
            client.importRecipe(credentials, link),
        )
    }

    @Test
    fun `an existing name changes nothing`() = runTest {
        enqueue(409, "\"Another recipe with that name already exists\"")

        assertEquals(NextcloudResult.Success(ImportOutcome.Exists), client.importRecipe(credentials, link))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            """"No recipe found on the page"|No recipe found on the page""",
            """{"msg":"Could not parse HTML code for site"}|Could not parse HTML code for site""",
            """{"message":" Invalid URL "}|Invalid URL""",
        ],
    )
    fun `a refusal carries Cookbook's message`(body: String, message: String) = runTest {
        enqueue(400, body)

        assertEquals(NextcloudResult.Success(ImportOutcome.Refused(message)), client.importRecipe(credentials, link))
    }

    @Test
    fun `a refusal without a readable message has none`() = runTest {
        enqueue(400, "<html>Bad Request</html>")
        enqueue(400, """{"msg":""}""")

        assertEquals(NextcloudResult.Success(ImportOutcome.Refused(null)), client.importRecipe(credentials, link))
        assertEquals(NextcloudResult.Success(ImportOutcome.Refused(null)), client.importRecipe(credentials, link))
    }

    @Test
    fun `rejected credentials need a new sign-in`() = runTest {
        enqueue(401, """{"message":"Current user is not logged in"}""")

        assertEquals(NextcloudResult.Failure(NextcloudError.Unauthorized), client.importRecipe(credentials, link))
    }

    @Test
    fun `a server failure is a server error`() = runTest {
        enqueue(500, "")

        assertEquals(NextcloudResult.Failure(NextcloudError.ServerError(500)), client.importRecipe(credentials, link))
    }

    @Test
    fun `an unreachable server is unreachable`() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build())

        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), client.importRecipe(credentials, link))
    }
}
