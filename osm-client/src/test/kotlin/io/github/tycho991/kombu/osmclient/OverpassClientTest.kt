package io.github.tycho991.kombu.osmclient

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Tasks 1.2 and 7.2 of store-detection: the lookup against a local stand-in for an Overpass server. */
class OverpassClientTest {
    private val server = MockWebServer()
    private lateinit var client: OverpassClient
    private val pauses = mutableListOf<Duration>()
    private val bounds = GridCell.of(GeoPoint(52.5163, 13.3777)).block

    @BeforeEach
    fun start() {
        server.start()
        client = OverpassClient(
            OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build(),
            server.url("/api/interpreter"),
            "Kombu/1.2.3",
            pause = { pauses += it },
        )
    }

    private fun busy(code: Int, retryAfter: String? = null) = MockResponse.Builder().code(code).apply {
        retryAfter?.let { addHeader("Retry-After", it) }
    }.build()

    private fun shops() = MockResponse.Builder().body(fixture("shops.json")).build()

    @AfterEach
    fun stop() {
        server.close()
    }

    @Test
    fun `shops from nodes and ways`() = runTest {
        server.enqueue(MockResponse.Builder().body(fixture("shops.json")).build())

        val result = client.shops(bounds)

        assertEquals(
            OverpassResult.Shops(
                listOf(
                    ShopCandidate(
                        StoreId(ElementType.NODE, 101),
                        "Bäckerei Korn",
                        "Hauptstraße 3",
                        GeoPoint(52.5160, 13.3780),
                        NODE_RADIUS_METERS,
                    ),
                    ShopCandidate(
                        StoreId(ElementType.WAY, 202),
                        "Markt am Platz",
                        "Hauptstraße 1",
                        GeoPoint(52.5165, 13.3775),
                        // Half the diagonal of 0.0010° by 0.0010° at 52.5°: about 65 m.
                        65,
                    ),
                    ShopCandidate(StoreId(ElementType.WAY, 303), "Kette", "Marktweg", GeoPoint(52.517, 13.379), 150),
                    ShopCandidate(StoreId(ElementType.RELATION, 404), "Getränke Eck", null, GeoPoint(52.51, 13.37), 30),
                ),
            ),
            result,
        )
    }

    @Test
    fun `the request names the block and nothing finer`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"elements":[]}""").build())

        client.shops(bounds)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/interpreter", request.url.encodedPath)
        assertEquals("Kombu/1.2.3", request.headers["User-Agent"])
        val body = URLDecoder.decode(request.body!!.utf8(), Charsets.UTF_8)
        assertTrue(body.startsWith("data=[out:json]"), body)
        assertTrue(body.contains("(52.500,13.350,52.530,13.395)"), body)
        assertFalse(body.contains("52.5163") || body.contains("13.3777"), body)
        assertTrue(body.contains("\"shop\"~\"^(supermarket|"), body)
        assertTrue(body.endsWith("out center bb tags;"), body)
    }

    @Test
    fun `too many requests, three times`() = runTest {
        repeat(3) { server.enqueue(busy(429)) }

        assertEquals(OverpassResult.Failure(OverpassFailure.LIMITED), client.shops(bounds))
        assertEquals(3, server.requestCount)
        assertEquals(listOf(2.seconds, 6.seconds), pauses)
    }

    @Test
    fun `a busy server answers on the next try`() = runTest {
        server.enqueue(busy(502))
        server.enqueue(shops())

        assertTrue(client.shops(bounds) is OverpassResult.Shops)
        assertEquals(2, server.requestCount)
        assertEquals(listOf(2.seconds), pauses)
    }

    @Test
    fun `the wait the server asks for replaces the pause`() = runTest {
        server.enqueue(busy(429, retryAfter = "10"))
        server.enqueue(busy(503))
        server.enqueue(shops())

        assertTrue(client.shops(bounds) is OverpassResult.Shops)
        assertEquals(listOf(10.seconds, 6.seconds), pauses)
    }

    @Test
    fun `a wait longer than half a minute ends the tries`() = runTest {
        server.enqueue(busy(429, retryAfter = "600"))

        assertEquals(OverpassResult.Failure(OverpassFailure.LIMITED), client.shops(bounds))
        assertEquals(1, server.requestCount)
        assertEquals(emptyList<Duration>(), pauses)
    }

    @Test
    fun `a gateway timeout, three times`() = runTest {
        repeat(3) { server.enqueue(busy(504)) }

        assertEquals(OverpassResult.Failure(OverpassFailure.SERVER), client.shops(bounds))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `another server error is not tried again`() = runTest {
        server.enqueue(busy(500))

        assertEquals(OverpassResult.Failure(OverpassFailure.SERVER), client.shops(bounds))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `no answer in time is tried again`() = runTest {
        server.enqueue(MockResponse.Builder().bodyDelay(3, TimeUnit.SECONDS).body("{}").build())
        server.enqueue(shops())

        assertTrue(client.shops(bounds) is OverpassResult.Shops)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a broken connection, three times`() = runTest {
        repeat(3) { server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build()) }

        assertEquals(OverpassResult.Failure(OverpassFailure.NETWORK), client.shops(bounds))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `an unreadable answer is not tried again`() = runTest {
        server.enqueue(MockResponse.Builder().body("<html>busy</html>").build())

        assertEquals(OverpassResult.Failure(OverpassFailure.UNREADABLE), client.shops(bounds))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an element of an unknown type or without a position is left out`() = runTest {
        server.enqueue(
            MockResponse.Builder().body(
                """{"elements":[
                  {"type":"area","id":1,"lat":1.0,"lon":1.0,"tags":{"name":"A"}},
                  {"type":"node","id":2,"tags":{"name":"B"}},
                  {"type":"node","id":3,"lat":1.0,"tags":{"name":"C"}},
                  {"type":"node","id":4,"lat":1.0,"lon":2.0,"tags":{"name":"  ","brand":" "}}
                ]}""",
            ).build(),
        )

        assertEquals(OverpassResult.Shops(emptyList()), client.shops(bounds))
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/$name")) { "missing fixture $name" }.readText()
}
