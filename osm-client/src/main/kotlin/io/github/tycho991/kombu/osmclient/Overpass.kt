package io.github.tycho991.kombu.osmclient

import kotlinx.coroutines.Dispatchers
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
 * Asks an Overpass server for shops (design D1 of store-detection). Requests carry only the query and a
 * `User-Agent`; the client never throws for network or server trouble.
 *
 * @param endpoint the server's interpreter address, such as `https://overpass-api.de/api/interpreter`.
 * @param userAgent names the app to the server, as Overpass asks, such as `Kombu/0.2.0`.
 */
public class OverpassClient(
    private val http: OkHttpClient,
    private val endpoint: HttpUrl,
    private val userAgent: String,
) {
    /** The named shops in [bounds]. */
    public suspend fun shops(bounds: Bounds): OverpassResult {
        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", userAgent)
            .post(FormBody.Builder().add("data", OverpassQuery.shops(bounds)).build())
            .build()
        return try {
            withContext(Dispatchers.IO) { http.newCall(request).executeAsync().use(::read) }
        } catch (_: IOException) {
            OverpassResult.Failure(OverpassFailure.NETWORK)
        }
    }

    private fun read(response: Response): OverpassResult = when {
        response.code == HTTP_TOO_MANY_REQUESTS -> OverpassResult.Failure(OverpassFailure.LIMITED)

        !response.isSuccessful -> OverpassResult.Failure(OverpassFailure.SERVER)

        else -> try {
            OverpassResult.Shops(parseShops(response.body.string()))
        } catch (_: SerializationException) {
            OverpassResult.Failure(OverpassFailure.UNREADABLE)
        } catch (_: IllegalArgumentException) {
            OverpassResult.Failure(OverpassFailure.UNREADABLE)
        }
    }

    private companion object {
        const val HTTP_TOO_MANY_REQUESTS = 429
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
