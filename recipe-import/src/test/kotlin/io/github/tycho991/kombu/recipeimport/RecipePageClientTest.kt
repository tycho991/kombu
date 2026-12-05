package io.github.tycho991.kombu.recipeimport

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

/**
 * Task 1.3 of recipe-from-link: spec recipe-import "Loading a recipe page", design D3. The server is a local HTTPS
 * MockWebServer with a test certificate; the pages are invented.
 */
class RecipePageClientTest {
    private val certificate = HeldCertificate.Builder()
        .commonName(LOOPBACK)
        .addSubjectAlternativeName(LOOPBACK)
        .addSubjectAlternativeName("localhost")
        .build()
    private val server = MockWebServer()
    private val trusting = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()

    /**
     * Like the app's client: it trusts the server, adds Nextcloud headers and would send cookies. It speaks HTTP/1.1,
     * because MockWebServer's chunked bodies are HTTP/1.1 framing.
     */
    private val appClient = OkHttpClient.Builder()
        .sslSocketFactory(trusting.sslSocketFactory(), trusting.trustManager)
        .protocols(listOf(Protocol.HTTP_1_1))
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Kombu")
                    .header("Authorization", "Basic c2VjcmV0")
                    .build(),
            )
        }
        .cookieJar(
            object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit

                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    listOf(Cookie.Builder().name("session").value("secret").domain(url.host).build())
            },
        )
        .build()
    private val client = RecipePageClient(appClient, appVersion = "1.2.3")

    @BeforeEach
    fun startServer() {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.start(InetAddress.getByName(LOOPBACK), 0)
    }

    @AfterEach
    fun stopServer() {
        server.close()
    }

    private fun html(body: String, contentType: String = "text/html; charset=utf-8") =
        MockResponse.Builder().setHeader("Content-Type", contentType).body(body).build()

    @Test
    fun `an HTML page is loaded and decoded`() = runTest {
        server.enqueue(html("<html><body>Grüße</body></html>"))
        val url = server.url("/rezepte/linsensuppe").toString()

        assertEquals(PageResult.Page("<html><body>Grüße</body></html>", url), client.load(url))
    }

    @Test
    fun `the request carries the generic user agent and no account data or cookies`() = runTest {
        server.enqueue(html("<html></html>"))

        val result = client.load(server.url("/rezept").toString())
        val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "no request, result $result" }

        assertEquals("Kombu/1.2.3 (recipe import)", request.headers["User-Agent"])
        assertEquals("text/html,application/xhtml+xml", request.headers["Accept"])
        assertNull(request.headers["Authorization"])
        assertNull(request.headers["Cookie"])
    }

    @Test
    fun `an http link is requested as https`() = runTest {
        server.enqueue(html("<html></html>"))
        val httpsUrl = server.url("/rezept")
        val httpUrl = httpsUrl.newBuilder().scheme("http").port(httpsUrl.port).build()

        val result = client.load(httpUrl.toString())

        assertEquals(PageResult.Page("<html></html>", httpsUrl.toString()), result)
        assertEquals("/rezept", checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)).url.encodedPath)
    }

    @Test
    fun `a redirect is followed`() = runTest {
        server.enqueue(MockResponse.Builder().code(301).setHeader("Location", "/rezepte/neu").build())
        server.enqueue(html("<html>neu</html>"))

        val result = client.load(server.url("/rezepte/alt").toString())

        assertEquals(PageResult.Page("<html>neu</html>", server.url("/rezepte/neu").toString()), result)
    }

    @Test
    fun `a redirect to http is not followed`() = runTest {
        server.enqueue(MockResponse.Builder().code(302).setHeader("Location", "http://example.org/rezept").build())

        assertEquals(PageResult.HttpError(302), client.load(server.url("/rezept").toString()))
    }

    @Test
    fun `a missing page is an HTTP error`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).body("<html>Nicht gefunden</html>").build())

        assertEquals(PageResult.HttpError(404), client.load(server.url("/weg").toString()))
    }

    @Test
    fun `a PDF is not HTML`() = runTest {
        server.enqueue(MockResponse.Builder().setHeader("Content-Type", "application/pdf").body("%PDF-1.7").build())

        assertEquals(PageResult.NotHtml, client.load(server.url("/rezept.pdf").toString()))
    }

    @Test
    fun `XHTML and a page without a content type are read`() = runTest {
        server.enqueue(html("<html/>", contentType = "application/xhtml+xml"))
        server.enqueue(MockResponse.Builder().removeHeader("Content-Type").body("<html/>").build())

        assertEquals("<html/>", (client.load(server.url("/a").toString()) as PageResult.Page).html)
        assertEquals("<html/>", (client.load(server.url("/b").toString()) as PageResult.Page).html)
    }

    @Test
    fun `a page over 2 MB with a Content-Length is too large`() = runTest {
        server.enqueue(html("x".repeat(THREE_MB)))

        assertEquals(PageResult.TooLarge, client.load(server.url("/gross").toString()))
    }

    @Test
    fun `a page over 2 MB without a Content-Length is too large`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .chunkedBody("x".repeat(THREE_MB), 64 * 1024)
                .build(),
        )

        assertEquals(PageResult.TooLarge, client.load(server.url("/gross").toString()))
    }

    @Test
    fun `a page of exactly 2 MB is read`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .chunkedBody("x".repeat(RecipePageClient.MAX_PAGE_BYTES.toInt()), 64 * 1024)
                .build(),
        )

        val page = client.load(server.url("/genau").toString()) as PageResult.Page

        assertEquals(RecipePageClient.MAX_PAGE_BYTES.toInt(), page.html.length)
    }

    @Test
    fun `a stalled body runs into the time limit`() = runTest {
        val impatient = RecipePageClient(appClient, appVersion = "1.2.3", callTimeout = 300.milliseconds)
        server.enqueue(html("x".repeat(1000)).newBuilder().throttleBody(10, 1, TimeUnit.SECONDS).build())

        assertEquals(PageResult.Timeout, impatient.load(server.url("/langsam").toString()))
    }

    @Test
    fun `the charset comes from the header`() = runTest {
        server.enqueue(latin1("<html>Grüße</html>", contentType = "text/html; charset=ISO-8859-1"))

        assertEquals("<html>Grüße</html>", (client.load(server.url("/").toString()) as PageResult.Page).html)
    }

    @Test
    fun `the charset comes from the meta tag when the header has none`() = runTest {
        val metaCharset = """<html><head><meta charset="windows-1252"></head><body>Grüße</body></html>"""
        val httpEquiv = """<meta http-equiv="Content-Type" content="text/html; charset=iso-8859-1"><p>Grüße</p>"""
        server.enqueue(latin1(metaCharset, contentType = "text/html"))
        server.enqueue(latin1(httpEquiv, contentType = "text/html"))

        assertEquals(metaCharset, (client.load(server.url("/a").toString()) as PageResult.Page).html)
        assertEquals(httpEquiv, (client.load(server.url("/b").toString()) as PageResult.Page).html)
    }

    @Test
    fun `an unknown meta charset and a byte order mark fall back to UTF-8`() = runTest {
        val unknown = """<meta charset="kein-zeichensatz"><p>Grüße</p>"""
        server.enqueue(html(unknown, contentType = "text/html"))
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body(Buffer().write(UTF8_BOM).writeUtf8("<p>Grüße</p>"))
                .build(),
        )

        assertEquals(unknown, (client.load(server.url("/a").toString()) as PageResult.Page).html)
        assertEquals("<p>Grüße</p>", (client.load(server.url("/b").toString()) as PageResult.Page).html)
    }

    @Test
    fun `a server that cannot be reached is unreachable`() = runTest {
        val closedPort = ServerSocket(0, 1, InetAddress.getByName(LOOPBACK)).use { it.localPort }

        assertEquals(PageResult.Unreachable, client.load("https://$LOOPBACK:$closedPort/rezept"))
    }

    @Test
    fun `an address that is not a web address is unreachable`() = runTest {
        assertEquals(PageResult.Unreachable, client.load("ftp://example.org/rezept"))
    }

    private fun latin1(body: String, contentType: String) = MockResponse.Builder()
        .setHeader("Content-Type", contentType)
        .body(Buffer().write(body.toByteArray(Charsets.ISO_8859_1)))
        .build()

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val THREE_MB = 3 * 1024 * 1024
        val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}
