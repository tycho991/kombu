package io.github.tycho991.kombu.recipeimport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.charset.Charset
import java.nio.charset.IllegalCharsetNameException
import java.nio.charset.UnsupportedCharsetException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/** What loading a recipe page gave (design D3). */
public sealed interface PageResult {
    /** The page's [html], decoded, and the [url] it was finally loaded from, after redirects. */
    public data class Page(val html: String, val url: String) : PageResult

    /** The server answered with the status [code], which is not a success. */
    public data class HttpError(val code: Int) : PageResult

    /** The answer is not an HTML page, for example a PDF or an image. */
    public data object NotHtml : PageResult

    /** The page is larger than [RecipePageClient.MAX_PAGE_BYTES]. */
    public data object TooLarge : PageResult

    /** The server could not be reached, or the address cannot be loaded. */
    public data object Unreachable : PageResult

    /** Loading took longer than the time limit. */
    public data object Timeout : PageResult
}

/**
 * Loads a recipe page for [RecipePage.read], with its own limits (spec recipe-import "Loading a recipe page", design
 * D3).
 *
 * The client is built from [baseClient] with `newBuilder()`, so it shares its connection pool and dispatcher, but it
 * drops the base client's interceptors and sends no credentials and no cookies. Each request carries only the generic
 * user agent `Kombu/<appVersion> (recipe import)`. An `http` link is loaded as `https`, and a redirect to `http` is not
 * followed. A page that is not HTML, larger than [MAX_PAGE_BYTES] or slower than [callTimeout] is not read. The body
 * is decoded with the charset of its `Content-Type`, else of its `<meta>` tag, else UTF-8.
 */
public class RecipePageClient(
    baseClient: OkHttpClient,
    appVersion: String,
    connectTimeout: Duration = 10.seconds,
    callTimeout: Duration = 20.seconds,
) {
    private val userAgent = "Kombu/$appVersion (recipe import)"
    private val client = baseClient.newBuilder()
        .apply {
            interceptors().clear()
            networkInterceptors().clear()
        }
        .authenticator(Authenticator.NONE)
        .proxyAuthenticator(Authenticator.NONE)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(true)
        .followSslRedirects(false)
        .connectTimeout(connectTimeout.toJavaDuration())
        .callTimeout(callTimeout.toJavaDuration())
        .build()

    /** Loads the page at [url], an `http` or `https` address. Never throws, except for cancellation. */
    public suspend fun load(url: String): PageResult {
        val httpsUrl = url.toHttpUrlOrNull()?.newBuilder()?.scheme("https")?.build() ?: return PageResult.Unreachable
        val request = Request.Builder()
            .url(httpsUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()
        return try {
            withContext(Dispatchers.IO) { client.newCall(request).executeAsync().use(::read) }
        } catch (_: InterruptedIOException) {
            PageResult.Timeout
        } catch (_: IOException) {
            PageResult.Unreachable
        }
    }

    private fun read(response: Response): PageResult {
        val type = response.body.contentType()
        val length = response.body.contentLength()
        return when {
            !response.isSuccessful -> PageResult.HttpError(response.code)
            type != null && !type.isHtml() -> PageResult.NotHtml
            length > MAX_PAGE_BYTES -> PageResult.TooLarge
            else -> readBody(response, type)
        }
    }

    /** The body, counted on the stream, so that a body without or with a wrong `Content-Length` is bounded too. */
    private fun readBody(response: Response, type: MediaType?): PageResult {
        val source = response.body.source()
        if (source.request(MAX_PAGE_BYTES + 1)) return PageResult.TooLarge
        val bytes = source.buffer.readByteArray()
        return PageResult.Page(PageCharset.decode(bytes, type), response.request.url.toString())
    }

    private fun MediaType.isHtml(): Boolean =
        (type == "text" && subtype == "html") || (type == "application" && subtype == "xhtml+xml")

    /** The limits of a page download. */
    public companion object {
        /** The largest page that is read: 2 MB. */
        public const val MAX_PAGE_BYTES: Long = 2L * 1024 * 1024
    }
}

/** The charset of a page: the `Content-Type`'s, else the `<meta>` tag's, else UTF-8 (design D3). */
internal object PageCharset {
    private const val SNIFF_BYTES = 4096
    private val META_CHARSET = Regex("""(?i)<meta[^>]+charset\s*=\s*["']?\s*([A-Za-z0-9_.:-]+)""")
    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun decode(bytes: ByteArray, type: MediaType?): String {
        if (bytes.take(UTF8_BOM.size) == UTF8_BOM.toList()) {
            return String(bytes, UTF8_BOM.size, bytes.size - UTF8_BOM.size, Charsets.UTF_8)
        }
        val charset = type?.charset() ?: sniff(bytes) ?: Charsets.UTF_8
        return String(bytes, charset)
    }

    /** The charset of a `<meta charset>` or `<meta http-equiv>` tag near the start of the page. */
    private fun sniff(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, SNIFF_BYTES), Charsets.ISO_8859_1)
        val name = META_CHARSET.find(head)?.groupValues?.get(1) ?: return null
        return try {
            Charset.forName(name)
        } catch (_: IllegalCharsetNameException) {
            null
        } catch (_: UnsupportedCharsetException) {
            null
        }
    }
}
