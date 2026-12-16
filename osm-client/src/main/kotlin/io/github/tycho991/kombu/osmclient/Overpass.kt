package io.github.tycho991.kombu.osmclient

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A shop found in OpenStreetMap, with the [name] and [address] Kombu shows (spec "Names of shops").
 *
 * @property name the shop's `name`, else its `brand`.
 * @property address `addr:street` with `addr:housenumber`, or `null` when the street is unknown.
 */
public data class ShopCandidate(
    override val id: StoreId,
    val name: String,
    val address: String?,
    override val center: GeoPoint,
    override val radiusMeters: Int,
) : StorePlace

/** What a lookup gave. */
public sealed interface OverpassResult {
    /**
     * The shops in the asked bounds.
     *
     * @property shops the named shops, in the server's order.
     */
    public data class Shops(val shops: List<ShopCandidate>) : OverpassResult

    /**
     * The lookup failed; nothing is known about the bounds.
     *
     * @property reason why it failed.
     */
    public data class Failure(val reason: OverpassFailure) : OverpassResult
}

/** Why a lookup failed. */
public enum class OverpassFailure {
    /** The server could not be reached, or the request timed out. */
    NETWORK,

    /** The server asks to wait (`429`). */
    LIMITED,

    /** The server answered with another error. */
    SERVER,

    /** The answer could not be read. */
    UNREADABLE,
}

/** The Overpass QL request for the shops of everyday goods in [bounds] (design D1 of store-detection). */
public object OverpassQuery {
    /** The values of `shop` Kombu asks for. */
    public val SHOP_TYPES: List<String> = listOf(
        "supermarket", "convenience", "chemist", "bakery", "butcher", "greengrocer", "beverages", "organic", "deli",
        "frozen_food", "farm", "department_store", "doityourself", "hardware",
    )

    /** The query text for [bounds]. */
    public fun shops(bounds: Bounds): String = "[out:json][timeout:$TIMEOUT_SECONDS];" +
        "nwr[\"shop\"~\"^(${SHOP_TYPES.joinToString("|")})$\"](${bounds.toOverpass()});" +
        "out center bb tags;"

    private const val TIMEOUT_SECONDS = 20
}

/**
 * Asks an Overpass server for shops (design D1 and D11 of store-detection). Requests carry only the query and a
 * `User-Agent`; the client never throws for network or server trouble. A busy server (`429`, `502`, `503`, `504`)
 * or no answer in time is tried again once per pause in [retryPauses]; a `Retry-After` in seconds replaces the
 * pause when it is at most [MAX_RETRY_AFTER], and a longer one ends the tries.
 *
 * @param endpoint the server's interpreter address, such as `https://overpass-api.de/api/interpreter`.
 * @param userAgent names the app to the server, as Overpass asks, such as `Kombu/0.2.0`.
 * @param retryPauses the pauses before the tries after the first, growing.
 * @param pause waits for a pause; tests pass one that only records it.
 */
public class OverpassClient(
    private val http: OkHttpClient,
    private val endpoint: HttpUrl,
    private val userAgent: String,
    private val retryPauses: List<Duration> = DEFAULT_RETRY_PAUSES,
    private val pause: suspend (Duration) -> Unit = { delay(it) },
) {
    /** The named shops in [bounds]. */
    public suspend fun shops(bounds: Bounds): OverpassResult {
        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", userAgent)
            .post(FormBody.Builder().add("data", OverpassQuery.shops(bounds)).build())
            .build()
        var attempt = once(request)
        for (planned in retryPauses) {
            val wait = attempt.retryAfter(planned) ?: break
            pause(wait)
            attempt = once(request)
        }
        return attempt.result
    }

    private suspend fun once(request: Request): Attempt = try {
        withContext(Dispatchers.IO) { http.newCall(request).executeAsync().use(::read) }
    } catch (_: IOException) {
        Attempt(OverpassResult.Failure(OverpassFailure.NETWORK), busy = true)
    }

    private fun read(response: Response): Attempt = when {
        response.code == HTTP_TOO_MANY_REQUESTS -> Attempt(
            OverpassResult.Failure(OverpassFailure.LIMITED),
            busy = true,
            retryAfter = response.header("Retry-After"),
        )

        !response.isSuccessful -> Attempt(
            OverpassResult.Failure(OverpassFailure.SERVER),
            busy = response.code in BUSY_CODES,
            retryAfter = response.header("Retry-After"),
        )

        else -> try {
            Attempt(OverpassResult.Shops(parseShops(response.body.string())))
        } catch (_: SerializationException) {
            Attempt(OverpassResult.Failure(OverpassFailure.UNREADABLE))
        } catch (_: IllegalArgumentException) {
            Attempt(OverpassResult.Failure(OverpassFailure.UNREADABLE))
        }
    }

    /** One request's [result]; [busy] when another try may help, with the server's `Retry-After` header. */
    private class Attempt(val result: OverpassResult, val busy: Boolean = false, val retryAfter: String? = null) {
        /** The pause before another try instead of [planned], or `null` when no other try follows. */
        fun retryAfter(planned: Duration): Duration? {
            val asked = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.seconds
            return when {
                !busy -> null
                asked == null -> planned
                else -> asked.takeIf { it <= MAX_RETRY_AFTER }
            }
        }
    }

    /** The defaults of the tries. */
    public companion object {
        /** The pauses before the second and the third try. */
        public val DEFAULT_RETRY_PAUSES: List<Duration> = listOf(2.seconds, 6.seconds)

        /** The longest wait a server may ask for before Kombu gives up on the lookup. */
        public val MAX_RETRY_AFTER: Duration = 30.seconds

        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val BUSY_CODES = setOf(502, 503, 504)
    }
}

/** The named shops in an Overpass JSON answer; throws [SerializationException] when it cannot be read. */
internal fun parseShops(json: String): List<ShopCandidate> =
    format.decodeFromString<OverpassAnswer>(json).elements.mapNotNull { it.toShop() }

/** How far a node reaches from its point, in meters (design D1 of store-detection). */
internal const val NODE_RADIUS_METERS = 40

/** The smallest radius of an area, in meters. */
internal const val MIN_AREA_RADIUS_METERS = 30

/** The largest radius of an area, in meters. */
internal const val MAX_AREA_RADIUS_METERS = 150

private val format = Json { ignoreUnknownKeys = true }

@Serializable
private data class OverpassAnswer(val elements: List<OverpassElement> = emptyList())

@Serializable
private data class OverpassElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassPoint? = null,
    val bounds: OverpassBounds? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    fun toShop(): ShopCandidate? {
        val name = tag("name") ?: tag("brand")
        val storeId = StoreId.parse("$type/$id")
        val point = center?.let { GeoPoint(it.lat, it.lon) } ?: lat?.let { la -> lon?.let { GeoPoint(la, it) } }
        return if (name == null || storeId == null || point == null) {
            null
        } else {
            ShopCandidate(storeId, name, address(), point, radius(storeId.type))
        }
    }

    private fun tag(key: String): String? = tags[key]?.trim()?.takeIf { it.isNotEmpty() }

    private fun address(): String? {
        val street = tag("addr:street") ?: return null
        val number = tag("addr:housenumber")
        return if (number == null) street else "$street $number"
    }

    private fun radius(type: ElementType): Int {
        val box = bounds
        if (type == ElementType.NODE || box == null) return NODE_RADIUS_METERS
        val diagonal = GeoPoint(box.minlat, box.minlon).distanceTo(GeoPoint(box.maxlat, box.maxlon))
        return (diagonal / 2).roundToInt().coerceIn(MIN_AREA_RADIUS_METERS, MAX_AREA_RADIUS_METERS)
    }
}

@Serializable
private data class OverpassPoint(val lat: Double, val lon: Double)

@Serializable
private data class OverpassBounds(val minlat: Double, val minlon: Double, val maxlat: Double, val maxlon: Double)
