package io.github.tycho991.kombu.caldavclient

import at.bitfire.dav4jvm.Property
import at.bitfire.dav4jvm.ktor.DavCalendar
import at.bitfire.dav4jvm.ktor.DavResource
import at.bitfire.dav4jvm.ktor.Response
import at.bitfire.dav4jvm.ktor.exception.DavException
import at.bitfire.dav4jvm.ktor.exception.ForbiddenException
import at.bitfire.dav4jvm.ktor.exception.GoneException
import at.bitfire.dav4jvm.ktor.exception.HttpException
import at.bitfire.dav4jvm.ktor.exception.NotFoundException
import at.bitfire.dav4jvm.ktor.exception.PreconditionFailedException
import at.bitfire.dav4jvm.ktor.exception.ServiceUnavailableException
import at.bitfire.dav4jvm.ktor.exception.UnauthorizedException
import at.bitfire.dav4jvm.ktor.responses
import at.bitfire.dav4jvm.property.caldav.CalDAV
import at.bitfire.dav4jvm.property.caldav.CalendarColor
import at.bitfire.dav4jvm.property.caldav.CalendarData
import at.bitfire.dav4jvm.property.caldav.CalendarHomeSet
import at.bitfire.dav4jvm.property.caldav.GetCTag
import at.bitfire.dav4jvm.property.caldav.SupportedCalendarComponentSet
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrincipal
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrivilegeSet
import at.bitfire.dav4jvm.property.webdav.DisplayName
import at.bitfire.dav4jvm.property.webdav.GetETag
import at.bitfire.dav4jvm.property.webdav.ResourceType
import at.bitfire.dav4jvm.property.webdav.SyncToken
import at.bitfire.dav4jvm.property.webdav.WebDAV
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.toNextcloudError
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.http.withCharset
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.toList
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.UUID

/**
 * Finds, creates, reads, writes and deletes task lists and tasks on the CalDAV server of a Nextcloud account
 * (design D2 of caldav-client).
 *
 * Requests go through Kombu's [httpClient], so its TLS settings, timeouts and user agent apply; every request
 * carries the account's Basic credentials. A write only succeeds if the server still holds the version Kombu
 * read, so a change made elsewhere comes back as [WriteResult.Conflict] and is never overwritten (R2).
 * No call throws for network, credential or server failures; each returns a [NextcloudResult].
 */
public class CalDavClient(httpClient: OkHttpClient) {
    private val engine: HttpClientEngine = OkHttp.create { preconfigured = httpClient }

    /** The task lists of the account: its own and shared ones that accept tasks; calendars for events are left out. */
    public suspend fun taskLists(credentials: NextcloudCredentials): NextcloudResult<List<TaskList>> =
        call(credentials) {
            homes(credentials).flatMap { home ->
                DavResource(this, home.toKtor()).propfind(1, *LIST_PROPERTIES).responses()
                    .mapNotNull { it.toTaskList() }
                    .toList()
            }
        }

    /** Creates a task list named [name] in the account's calendar home; the new list accepts tasks only. */
    public suspend fun createTaskList(credentials: NextcloudCredentials, name: String): NextcloudResult<TaskList> =
        call(credentials) {
            val home = homes(credentials).firstOrNull() ?: throw UnexpectedAnswer()
            val href = home.newBuilder().addPathSegment(UUID.randomUUID().toString()).addPathSegment("").build()
            DavResource(this, href.toKtor()).mkCol(mkCalendarBody(name), MKCALENDAR) {}
            DavResource(this, href.toKtor()).propfind(0, *LIST_PROPERTIES).responses()
                .mapNotNull { it.toTaskList() }
                .firstOrNull() ?: throw UnexpectedAnswer()
        }

    /** The address and ETag of every task in [list], without the tasks' content. */
    public suspend fun taskEntries(
        credentials: NextcloudCredentials,
        list: TaskList,
    ): NextcloudResult<List<TaskEntry>> = call(credentials) {
        DavCalendar(this, list.href.toKtor()).calendarQuery(VTODO, null, null).responses()
            .mapNotNull { response -> response.etag()?.let { TaskEntry(response.href.toOkHttp(), it) } }
            .toList()
    }

    /**
     * The content of the tasks at [hrefs] in [list], fetched in batches of at most [MULTIGET_BATCH] tasks.
     * Tasks that no longer exist are left out.
     */
    public suspend fun fetchTasks(
        credentials: NextcloudCredentials,
        list: TaskList,
        hrefs: List<HttpUrl>,
    ): NextcloudResult<List<TaskResource>> = call(credentials) {
        hrefs.chunked(MULTIGET_BATCH).flatMap { batch ->
            DavCalendar(this, list.href.toKtor()).multiget(batch.map { it.toKtor() }).responses()
                .mapNotNull { response ->
                    val etag = response.etag()
                    val ics = response[CalendarData::class.java]?.iCalendar
                    if (etag != null && ics != null) TaskResource(response.href.toOkHttp(), etag, ics) else null
                }
                .toList()
        }
    }

    /**
     * Writes the task [ics] to [href] if the server holds what Kombu [expected] there: no task for
     * [Expected.New], or the version with the given ETag for [Expected.Version].
     */
    public suspend fun putTask(
        credentials: NextcloudCredentials,
        href: HttpUrl,
        ics: String,
        expected: Expected,
    ): NextcloudResult<WriteResult> = call(credentials) {
        val condition = when (expected) {
            Expected.New -> headersOf(HttpHeaders.IfNoneMatch, "*")
            is Expected.Version -> headersOf(HttpHeaders.IfMatch, expected.etag)
        }
        guarded(href) {
            DavResource(this, href.toKtor()).put(TextContent(ics, CALENDAR), condition) { response ->
                WriteResult.Written(response.headers[HttpHeaders.ETag]?.takeUnless { it.startsWith(WEAK_PREFIX) })
            }
        }
    }

    /** Deletes the task at [href] if the server still holds the version with [etag]. */
    public suspend fun deleteTask(
        credentials: NextcloudCredentials,
        href: HttpUrl,
        etag: String,
    ): NextcloudResult<WriteResult> = call(credentials) {
        guarded(href) {
            DavResource(this, href.toKtor()).delete(headersOf(HttpHeaders.IfMatch, etag)) { WriteResult.Written(null) }
        }
    }

    /**
     * Runs a conditional [write] and maps its refusals. Nextcloud answers `412` also when the task is missing, so
     * the client then asks for the task's ETag: `404` means [WriteResult.Gone], anything else a conflict.
     * Nextcloud also answers `404` to every write into a list shared read-only, so after a `404` or `410` the
     * client asks for the account's privileges on the list: readable but not writable means
     * [WriteResult.ReadOnly], as does a `403` from other servers.
     */
    private suspend fun HttpClient.guarded(href: HttpUrl, write: suspend () -> WriteResult): WriteResult = try {
        write()
    } catch (_: PreconditionFailedException) {
        if (exists(href)) WriteResult.Conflict else WriteResult.Gone
    } catch (_: ForbiddenException) {
        WriteResult.ReadOnly
    } catch (_: NotFoundException) {
        missing(href)
    } catch (_: GoneException) {
        missing(href)
    }

    /** The calendar homes of the account, found through its principal. */
    private suspend fun HttpClient.homes(credentials: NextcloudCredentials): List<HttpUrl> {
        val root = credentials.server.resolve(DAV_ROOT)
        val principal = property(root, WebDAV.CurrentUserPrincipal, CurrentUserPrincipal::class.java)
            ?.href?.let(root::resolve) ?: throw UnexpectedAnswer()
        return property(principal, CalDAV.CalendarHomeSet, CalendarHomeSet::class.java)
            ?.hrefs.orEmpty()
            .mapNotNull(principal::resolve)
    }

    /** Runs [block] with an HTTP client that authenticates as [credentials] and maps every failure. */
    private suspend fun <T> call(
        credentials: NextcloudCredentials,
        block: suspend HttpClient.() -> T,
    ): NextcloudResult<T> = try {
        authenticated(credentials).use { NextcloudResult.Success(it.block()) }
    } catch (_: UnauthorizedException) {
        NextcloudResult.Failure(NextcloudError.Unauthorized)
    } catch (_: ServiceUnavailableException) {
        NextcloudResult.Failure(NextcloudError.Maintenance)
    } catch (e: HttpException) {
        NextcloudResult.Failure(NextcloudError.ServerError(e.statusCode))
    } catch (e: DavException) {
        NextcloudResult.Failure(NextcloudError.ServerError(e.statusCode ?: HTTP_MULTI_STATUS))
    } catch (_: UnexpectedAnswer) {
        NextcloudResult.Failure(NextcloudError.ServerError(HTTP_MULTI_STATUS))
    } catch (e: IOException) {
        NextcloudResult.Failure(e.toNextcloudError())
    }

    /** A client on the shared engine; closing it leaves the engine and Kombu's OkHttp client open. */
    private fun authenticated(credentials: NextcloudCredentials): HttpClient = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        defaultRequest { header(HttpHeaders.Authorization, credentials.authorizationHeader()) }
    }

    /** The server answered, but without what CalDAV requires, such as a principal or a calendar home. */
    private class UnexpectedAnswer : Exception()

    private companion object {
        /** The most tasks fetched in one `calendar-multiget` request. */
        const val MULTIGET_BATCH = 50
        const val DAV_ROOT = "remote.php/dav/"
        const val VTODO = "VTODO"
        const val MKCALENDAR = "MKCALENDAR"
        const val WEAK_PREFIX = "W/"
        const val HTTP_MULTI_STATUS = 207
        val CALENDAR = ContentType("text", "calendar").withCharset(Charsets.UTF_8)

        val LIST_PROPERTIES = arrayOf(
            WebDAV.ResourceType,
            WebDAV.DisplayName,
            CalDAV.CalendarColor,
            CalDAV.SupportedCalendarComponentSet,
            CalDAV.GetCTag,
            WebDAV.SyncToken,
            WebDAV.CurrentUserPrivilegeSet,
        )

        fun HttpUrl.toKtor(): Url = Url(toString())

        fun Url.toOkHttp(): HttpUrl = toString().toHttpUrl()

        fun Response.etag(): String? = this[GetETag::class.java]?.rawETag

        /** A task list for a calendar collection that declares tasks among its components, or `null`. */
        fun Response.toTaskList(): TaskList? {
            val isCalendar = this[ResourceType::class.java]?.types?.contains(CalDAV.Calendar) == true
            val takesTasks = this[SupportedCalendarComponentSet::class.java]?.supportsTasks == true
            return if (isCalendar && takesTasks) {
                TaskList(
                    href = href.toOkHttp(),
                    name = this[DisplayName::class.java]?.displayName,
                    color = this[CalendarColor::class.java]?.color,
                    ctag = this[GetCTag::class.java]?.cTag,
                    syncToken = this[SyncToken::class.java]?.token,
                    writable = this[CurrentUserPrivilegeSet::class.java]?.mayWriteContent ?: true,
                )
            } else {
                null
            }
        }

        fun mkCalendarBody(name: String): String = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<cal:mkcalendar xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav">""" +
            """<d:set><d:prop><d:displayname>${name.escapeXml()}</d:displayname>""" +
            """<cal:supported-calendar-component-set><cal:comp name="$VTODO"/>""" +
            """</cal:supported-calendar-component-set></d:prop></d:set></cal:mkcalendar>"""

        fun String.escapeXml(): String =
            replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}

/** The address for a new task with [uid] in this list. */
public fun TaskList.taskHref(uid: String): HttpUrl = href.newBuilder().addPathSegment("$uid.ics").build()

/** Why a write to [href] found nothing: the list is read-only for the account, or the task or list is gone. */
private suspend fun HttpClient.missing(href: HttpUrl): WriteResult {
    val list = checkNotNull(href.resolve("./"))
    val privileges = try {
        property(list, WebDAV.CurrentUserPrivilegeSet, CurrentUserPrivilegeSet::class.java)
    } catch (_: NotFoundException) {
        null
    }
    return if (privileges?.mayRead == true && !privileges.mayWriteContent) WriteResult.ReadOnly else WriteResult.Gone
}

/** Whether a resource exists at [href], asked by its ETag. */
private suspend fun HttpClient.exists(href: HttpUrl): Boolean = try {
    DavResource(this, Url(href.toString())).propfind(0, WebDAV.GetETag).collect {}
    true
} catch (_: NotFoundException) {
    false
}

/** The property [name] of the resource at [url], or `null` when the server does not report it. */
private suspend fun <T : Property> HttpClient.property(url: HttpUrl, name: Property.Name, type: Class<T>): T? =
    DavResource(this, Url(url.toString())).propfind(0, name).responses().mapNotNull { it[type] }.firstOrNull()
