package io.github.tycho991.kombu.caldavclient

import at.bitfire.dav4jvm.Property
import at.bitfire.dav4jvm.ktor.DavCalendar
import at.bitfire.dav4jvm.ktor.DavResource
import at.bitfire.dav4jvm.ktor.MultiStatusItem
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
import at.bitfire.dav4jvm.property.caldav.CalendarDescription
import at.bitfire.dav4jvm.property.caldav.CalendarHomeSet
import at.bitfire.dav4jvm.property.caldav.GetCTag
import at.bitfire.dav4jvm.property.caldav.SupportedCalendarComponentSet
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrincipal
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrivilegeSet
import at.bitfire.dav4jvm.property.webdav.DisplayName
import at.bitfire.dav4jvm.property.webdav.GetETag
import at.bitfire.dav4jvm.property.webdav.Owner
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
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.http.isSuccess
import io.ktor.http.withCharset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.toList
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Instant
import java.util.UUID

/**
 * Finds, creates, reads, writes and deletes task lists and tasks, and calendars and events, on the CalDAV server of a
 * Nextcloud account (design D2 of caldav-client, design D1 of meal-plan).
 *
 * Requests go through Kombu's [httpClient], so its TLS settings, timeouts and user agent apply; every request
 * carries the account's Basic credentials. A write only succeeds if the server still holds the version Kombu
 * read, so a change made elsewhere comes back as [WriteResult.Conflict] and is never overwritten (R2).
 * No call throws for network, credential or server failures; each returns a [NextcloudResult].
 */
// Each public function is one CalDAV operation Kombu needs, and the private ones share discovery, guarded writes and
// error mapping between tasks and events; splitting the client would duplicate them.
@Suppress("TooManyFunctions")
public class CalDavClient(httpClient: OkHttpClient) {
    private val engine: HttpClientEngine = OkHttp.create { preconfigured = httpClient }

    /** The task lists of the account: its own and shared ones that accept tasks; calendars for events are left out. */
    public suspend fun taskLists(credentials: NextcloudCredentials): NextcloudResult<List<TaskList>> =
        call(credentials) {
            val principal = principal(credentials)
            collections(principal).mapNotNull { it.toTaskList(principal) }
        }

    /** Creates a task list named [name] in the account's calendar home; the new list accepts tasks only. */
    public suspend fun createTaskList(credentials: NextcloudCredentials, name: String): NextcloudResult<TaskList> =
        call(credentials) {
            val principal = principal(credentials)
            val href = newCollection(principal)
            DavResource(this, href.toKtor()).mkCol(mkCalendarBody(name, VTODO, null), MKCALENDAR) {}
            DavResource(this, href.toKtor()).propfind(0, *LIST_PROPERTIES).responses()
                .mapNotNull { it.toTaskList(principal) }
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
        multiget(list.href, hrefs) { href, etag, ics -> TaskResource(href, etag, ics) }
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
    ): NextcloudResult<WriteResult> = call(credentials) { put(href, ics, expected) }

    /** Deletes the task at [href] if the server still holds the version with [etag]. */
    public suspend fun deleteTask(
        credentials: NextcloudCredentials,
        href: HttpUrl,
        etag: String,
    ): NextcloudResult<WriteResult> = call(credentials) { delete(href, etag) }

    /**
     * The calendars for events of the account: its own and shared ones that accept events, with their description
     * and whether the account owns them; task lists that accept tasks only are left out.
     */
    public suspend fun calendars(credentials: NextcloudCredentials): NextcloudResult<List<EventCalendar>> =
        call(credentials) {
            val principal = principal(credentials)
            collections(principal).mapNotNull { it.toEventCalendar(principal) }
        }

    /**
     * Creates a calendar named [name] with [color] as `#RRGGBB`, or none, in the account's calendar home; the new
     * calendar accepts events only.
     */
    public suspend fun createCalendar(
        credentials: NextcloudCredentials,
        name: String,
        color: String?,
    ): NextcloudResult<EventCalendar> = call(credentials) {
        val principal = principal(credentials)
        val href = newCollection(principal)
        DavResource(this, href.toKtor()).mkCol(mkCalendarBody(name, VEVENT, color), MKCALENDAR) {}
        DavResource(this, href.toKtor()).propfind(0, *CALENDAR_PROPERTIES).responses()
            .mapNotNull { it.toEventCalendar(principal) }
            .firstOrNull() ?: throw UnexpectedAnswer()
    }

    /**
     * Replaces the description of [calendar] with [text]. For a calendar the account does not own, nothing is sent
     * and the result is [DescriptionResult.NotOwner]: Nextcloud would keep a sharee's description for the sharee
     * only, so the household would no longer share it (design D3 of meal-plan).
     */
    public suspend fun setCalendarDescription(
        credentials: NextcloudCredentials,
        calendar: EventCalendar,
        text: String,
    ): NextcloudResult<DescriptionResult> = if (!calendar.owned) {
        NextcloudResult.Success(DescriptionResult.NotOwner)
    } else {
        call(credentials) {
            // A 207 answer can still refuse the property: its propstat status tells.
            val refused = DavResource(this, calendar.href.toKtor())
                .proppatch(mapOf(CalDAV.CalendarDescription to text), emptyList())
                .responses()
                .toList()
                .flatMap { it.propstat }
                .firstOrNull { !it.status.isSuccess() }
            if (refused != null) throw RefusedProperty(refused.status.value)
            DescriptionResult.Written
        }
    }

    /**
     * The users and groups the task list or calendar at [collection] is shared with, each with whether they may
     * write, as its owner sees them in Nextcloud's `oc:invite` (design D1 of list-sharing). Shares made outside Kombu
     * are included. A collection shared with nobody, or one the account does not own, has none. Each user or group is
     * listed once, with its first entry, also when the server reports it twice.
     */
    public suspend fun shares(credentials: NextcloudCredentials, collection: HttpUrl): NextcloudResult<List<Share>> =
        call(credentials) {
            val root = davRoot(credentials)
            property(collection, Invite.NAME, Invite::class.java)?.entries.orEmpty().map { entry ->
                val principal = principalOf(entry.href, root)
                Share(Sharee(principal, entry.commonName, group = !principal.startsWith(USERS)), entry.readWrite)
            }.distinctBy { it.sharee.principal }
        }

    /**
     * The users and groups of the server whose display name or login name contains [text], found with a
     * `principal-property-search` (design D1 of list-sharing). The account itself and principals that are neither
     * users nor groups, such as rooms, are left out, and each one found is listed once. A blank [text] finds nobody
     * and sends nothing.
     */
    public suspend fun searchSharees(credentials: NextcloudCredentials, text: String): NextcloudResult<List<Sharee>> =
        if (text.isBlank()) {
            NextcloudResult.Success(emptyList())
        } else {
            call(credentials) {
                val root = davRoot(credentials)
                val self = principalOf(principal(credentials).toString(), root)
                PrincipalCollection(this, checkNotNull(root.resolve(PRINCIPALS)).toKtor())
                    .principalSearch(principalSearchBody(text.trim()))
                    .responses()
                    .mapNotNull { response ->
                        val principal = principalOf(response.href.toString(), root)
                        val group = principal.startsWith(GROUPS)
                        val known = group || principal.startsWith(USERS)
                        if (principal == self || !known) {
                            null
                        } else {
                            Sharee(principal, response[DisplayName::class.java]?.displayName, group)
                        }
                    }
                    .toList()
                    .distinctBy { it.principal }
            }
        }

    /**
     * Shares the task list or calendar at [collection] with [sharee] for reading and writing, with one `oc:share`
     * POST that only adds: the existing shares stay as they are, and Kombu never sends `oc:remove` (design D1 of
     * list-sharing, R2). When the account does not [own][owned] the collection, nothing is sent and the result is
     * [ShareResult.NotOwner].
     */
    public suspend fun share(
        credentials: NextcloudCredentials,
        collection: HttpUrl,
        owned: Boolean,
        sharee: Sharee,
    ): NextcloudResult<ShareResult> = if (!owned) {
        NextcloudResult.Success(ShareResult.NotOwner)
    } else {
        call(credentials) {
            DavResource(this, collection.toKtor()).post(TextContent(shareBody(sharee.principal), XML), headersOf()) {}
            ShareResult.Shared
        }
    }

    /**
     * The address and ETag of every event in [calendar] that overlaps the period from [from] to [to], recurring events
     * included when one of their occurrences does, without the events' content.
     */
    public suspend fun eventEntries(
        credentials: NextcloudCredentials,
        calendar: EventCalendar,
        from: Instant,
        to: Instant,
    ): NextcloudResult<List<EventEntry>> = call(credentials) {
        DavCalendar(this, calendar.href.toKtor()).calendarQuery(VEVENT, from, to).responses()
            .mapNotNull { response -> response.etag()?.let { EventEntry(response.href.toOkHttp(), it) } }
            .toList()
    }

    /**
     * The content of the events at [hrefs] in [calendar], fetched in batches of at most [MULTIGET_BATCH] events.
     * Events that no longer exist are left out.
     */
    public suspend fun fetchEvents(
        credentials: NextcloudCredentials,
        calendar: EventCalendar,
        hrefs: List<HttpUrl>,
    ): NextcloudResult<List<EventResource>> = call(credentials) {
        multiget(calendar.href, hrefs) { href, etag, ics -> EventResource(href, etag, ics) }
    }

    /**
     * Writes the event [ics] to [href] if the server holds what Kombu [expected] there: no event for
     * [Expected.New], or the version with the given ETag for [Expected.Version].
     */
    public suspend fun putEvent(
        credentials: NextcloudCredentials,
        href: HttpUrl,
        ics: String,
        expected: Expected,
    ): NextcloudResult<WriteResult> = call(credentials) { put(href, ics, expected) }

    /** Deletes the event at [href] if the server still holds the version with [etag]. */
    public suspend fun deleteEvent(
        credentials: NextcloudCredentials,
        href: HttpUrl,
        etag: String,
    ): NextcloudResult<WriteResult> = call(credentials) { delete(href, etag) }

    private suspend fun HttpClient.put(href: HttpUrl, ics: String, expected: Expected): WriteResult {
        val condition = when (expected) {
            Expected.New -> headersOf(HttpHeaders.IfNoneMatch, "*")
            is Expected.Version -> headersOf(HttpHeaders.IfMatch, expected.etag)
        }
        return guarded(href) {
            DavResource(this, href.toKtor()).put(TextContent(ics, CALENDAR), condition) { response ->
                WriteResult.Written(response.headers[HttpHeaders.ETag]?.takeUnless { it.startsWith(WEAK_PREFIX) })
            }
        }
    }

    private suspend fun HttpClient.delete(href: HttpUrl, etag: String): WriteResult = guarded(href) {
        DavResource(this, href.toKtor()).delete(headersOf(HttpHeaders.IfMatch, etag)) { WriteResult.Written(null) }
    }

    /** The objects at [hrefs] in the collection at [collection], fetched in batches and made by [make]. */
    private suspend fun <T> HttpClient.multiget(
        collection: HttpUrl,
        hrefs: List<HttpUrl>,
        make: (HttpUrl, String, String) -> T,
    ): List<T> = hrefs.chunked(MULTIGET_BATCH).flatMap { batch ->
        DavCalendar(this, collection.toKtor()).multiget(batch.map { it.toKtor() }).responses()
            .mapNotNull { response ->
                val etag = response.etag()
                val ics = response[CalendarData::class.java]?.iCalendar
                if (etag != null && ics != null) make(response.href.toOkHttp(), etag, ics) else null
            }
            .toList()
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

    /** The account's principal, found through the DAV root. */
    private suspend fun HttpClient.principal(credentials: NextcloudCredentials): HttpUrl {
        val root = credentials.server.resolve(DAV_ROOT)
        return property(root, WebDAV.CurrentUserPrincipal, CurrentUserPrincipal::class.java)
            ?.href?.let(root::resolve) ?: throw UnexpectedAnswer()
    }

    /** The DAV root of the account's server. */
    private fun davRoot(credentials: NextcloudCredentials): HttpUrl = credentials.server.resolve(DAV_ROOT)

    /** The calendar homes of the account, found through its [principal]. */
    private suspend fun HttpClient.homes(principal: HttpUrl): List<HttpUrl> =
        property(principal, CalDAV.CalendarHomeSet, CalendarHomeSet::class.java)
            ?.hrefs.orEmpty()
            .mapNotNull(principal::resolve)

    /** Every collection in the calendar homes of [principal], with the properties of task lists and calendars. */
    private suspend fun HttpClient.collections(principal: HttpUrl): List<Response> = homes(principal).flatMap { home ->
        DavResource(this, home.toKtor()).propfind(1, *CALENDAR_PROPERTIES).responses().toList()
    }

    /** A new address for a collection in the first calendar home of [principal]. */
    private suspend fun HttpClient.newCollection(principal: HttpUrl): HttpUrl {
        val home = homes(principal).firstOrNull() ?: throw UnexpectedAnswer()
        return home.newBuilder().addPathSegment(UUID.randomUUID().toString()).addPathSegment("").build()
    }

    /** Runs [block] with an HTTP client that authenticates as [credentials] and maps every failure. */
    private suspend fun <T> call(
        credentials: NextcloudCredentials,
        block: suspend HttpClient.() -> T,
    ): NextcloudResult<T> = try {
        NextcloudProperties.register()
        authenticated(credentials).use { NextcloudResult.Success(it.block()) }
    } catch (_: UnauthorizedException) {
        NextcloudResult.Failure(NextcloudError.Unauthorized)
    } catch (_: ServiceUnavailableException) {
        NextcloudResult.Failure(NextcloudError.Maintenance)
    } catch (e: HttpException) {
        NextcloudResult.Failure(NextcloudError.ServerError(e.statusCode))
    } catch (e: DavException) {
        NextcloudResult.Failure(NextcloudError.ServerError(e.statusCode ?: HTTP_MULTI_STATUS))
    } catch (e: RefusedProperty) {
        NextcloudResult.Failure(NextcloudError.ServerError(e.status))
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

    /** The server answered a property change with a multistatus that refuses the property with [status]. */
    private class RefusedProperty(val status: Int) : Exception()

    private companion object {
        /** The most objects fetched in one `calendar-multiget` request. */
        const val MULTIGET_BATCH = 50
        const val DAV_ROOT = "remote.php/dav/"
        const val VTODO = "VTODO"
        const val VEVENT = "VEVENT"
        const val MKCALENDAR = "MKCALENDAR"
        const val WEAK_PREFIX = "W/"
        const val HTTP_MULTI_STATUS = 207
        const val PRINCIPALS = "principals/"
        const val USERS = "principals/users/"
        const val GROUPS = "principals/groups/"
        const val PRINCIPAL_SCHEME = "principal:"
        val CALENDAR = ContentType("text", "calendar").withCharset(Charsets.UTF_8)
        val XML = ContentType.Application.Xml.withCharset(Charsets.UTF_8)

        val LIST_PROPERTIES = arrayOf(
            WebDAV.ResourceType,
            WebDAV.DisplayName,
            CalDAV.CalendarColor,
            CalDAV.SupportedCalendarComponentSet,
            CalDAV.GetCTag,
            WebDAV.SyncToken,
            WebDAV.CurrentUserPrivilegeSet,
            WebDAV.Owner,
            OwnerDisplayName.NAME,
            Invite.NAME,
        )

        val CALENDAR_PROPERTIES = LIST_PROPERTIES + arrayOf(CalDAV.CalendarDescription)

        fun HttpUrl.toKtor(): Url = Url(toString())

        fun Url.toOkHttp(): HttpUrl = toString().toHttpUrl()

        fun Response.etag(): String? = this[GetETag::class.java]?.rawETag

        /**
         * A task list for a calendar collection that declares tasks among its components, or `null`. It is
         * [TaskList.owned] when its `DAV:owner` is [principal] or missing (design D3 of shared-list-names).
         */
        fun Response.toTaskList(principal: HttpUrl): TaskList? {
            val isCalendar = this[ResourceType::class.java]?.types?.contains(CalDAV.Calendar) == true
            val takesTasks = this[SupportedCalendarComponentSet::class.java]?.supportsTasks == true
            return if (isCalendar && takesTasks) {
                val sharing = sharing(principal, ownerMissing = true)
                TaskList(
                    href = href.toOkHttp(),
                    name = sharing.name(this[DisplayName::class.java]?.displayName),
                    color = this[CalendarColor::class.java]?.color,
                    ctag = this[GetCTag::class.java]?.cTag,
                    syncToken = this[SyncToken::class.java]?.token,
                    writable = this[CurrentUserPrivilegeSet::class.java]?.mayWriteContent ?: true,
                    owned = sharing.owned,
                    ownerName = sharing.ownerName,
                    sharedByMe = sharing.sharedByMe,
                )
            } else {
                null
            }
        }

        /**
         * A calendar for events that declares them among its components, or that declares no components and so
         * accepts all (RFC 4791); `null` for anything else. It is [EventCalendar.owned] when its `DAV:owner` is
         * [principal]; unlike a task list, a calendar without an owner is not owned, so that Kombu never changes the
         * description of a calendar it may not own (design D3 of meal-plan).
         */
        fun Response.toEventCalendar(principal: HttpUrl): EventCalendar? {
            val isCalendar = this[ResourceType::class.java]?.types?.contains(CalDAV.Calendar) == true
            val takesEvents = this[SupportedCalendarComponentSet::class.java]?.supportsEvents ?: true
            return if (isCalendar && takesEvents) {
                val sharing = sharing(principal, ownerMissing = false)
                EventCalendar(
                    href = href.toOkHttp(),
                    name = sharing.name(this[DisplayName::class.java]?.displayName),
                    color = this[CalendarColor::class.java]?.color,
                    description = this[CalendarDescription::class.java]?.description,
                    ctag = this[GetCTag::class.java]?.cTag,
                    writable = this[CurrentUserPrivilegeSet::class.java]?.mayWriteContent ?: true,
                    owned = sharing.owned,
                    ownerName = sharing.ownerName,
                    sharedByMe = sharing.sharedByMe,
                )
            } else {
                null
            }
        }

        /**
         * Who owns this collection and whether it is shared (design D1 to D3 of shared-list-names): owned when its
         * `DAV:owner` is [principal], or [ownerMissing] when the server reports no owner.
         */
        fun Response.sharing(principal: HttpUrl, ownerMissing: Boolean): Sharing {
            val owner = this[Owner::class.java]?.href
            val owned = if (owner == null) ownerMissing else href.toOkHttp().resolve(owner) == principal
            return Sharing(
                owned = owned,
                ownerName = this[OwnerDisplayName::class.java]?.name.takeUnless { owned },
                sharedByMe = owned && this[Invite::class.java]?.entries.orEmpty().isNotEmpty(),
            )
        }

        fun mkCalendarBody(name: String, component: String, color: String?): String =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<cal:mkcalendar xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" """ +
                """xmlns:x1="http://apple.com/ns/ical/">""" +
                """<d:set><d:prop><d:displayname>${name.escapeXml()}</d:displayname>""" +
                color?.let { "<x1:calendar-color>${it.escapeXml()}</x1:calendar-color>" }.orEmpty() +
                """<cal:supported-calendar-component-set><cal:comp name="$component"/>""" +
                """</cal:supported-calendar-component-set></d:prop></d:set></cal:mkcalendar>"""

        /**
         * The principal in [href] relative to the DAV [root], such as `principals/users/kim`: Nextcloud names it as
         * `principal:principals/users/kim` in shares and by its absolute, percent-encoded path in search results. The
         * path is decoded, so that both give the principal as Nextcloud stores it, such as
         * `principals/groups/Family+Members` for the path `principals/groups/Family%2BMembers`.
         */
        fun principalOf(href: String, root: HttpUrl): String {
            val path = href.removePrefix(PRINCIPAL_SCHEME)
            val absolute = root.resolve(path)?.takeIf { path.startsWith("/") || path.contains("://") }
                ?: return path.trim('/')
            val segments = absolute.pathSegments.filter { it.isNotEmpty() }
            val rootSegments = root.pathSegments.filter { it.isNotEmpty() }
            val relative = if (segments.take(rootSegments.size) == rootSegments) {
                segments.drop(rootSegments.size)
            } else {
                segments
            }
            return relative.joinToString("/")
        }

        fun principalSearchBody(text: String): String = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<d:principal-property-search xmlns:d="DAV:" test="anyof">""" +
            """<d:property-search><d:prop><d:displayname/></d:prop>""" +
            """<d:match>${text.escapeXml()}</d:match></d:property-search>""" +
            """<d:prop><d:displayname/></d:prop><d:apply-to-principal-collection-set/>""" +
            """</d:principal-property-search>"""

        fun shareBody(principal: String): String = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<o:share xmlns:d="DAV:" xmlns:o="http://owncloud.org/ns"><o:set>""" +
            """<d:href>$PRINCIPAL_SCHEME${principal.escapeXml()}</d:href><o:read-write/>""" +
            """</o:set></o:share>"""

        fun String.escapeXml(): String =
            replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}

/** The address for a new task with [uid] in this list. */
public fun TaskList.taskHref(uid: String): HttpUrl = href.newBuilder().addPathSegment("$uid.ics").build()

/** The address for a new event with [uid] in this calendar. */
public fun EventCalendar.eventHref(uid: String): HttpUrl = href.newBuilder().addPathSegment("$uid.ics").build()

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

/** The principals collection, which answers the search of users and groups with a `REPORT`. */
private class PrincipalCollection(client: HttpClient, url: Url) : DavResource(client, url) {
    /** Sends the `principal-property-search` [body] and returns the multistatus answer. */
    fun principalSearch(body: String): Flow<MultiStatusItem> = multiStatusFlow {
        httpClient.prepareRequest {
            url(location)
            method = HttpMethod("REPORT")
            header("Depth", "0")
            setBody(TextContent(body, ContentType.Application.Xml.withCharset(Charsets.UTF_8)))
            acceptXml()
        }
    }
}

/** The owner and sharing of one collection, as the client reports them. */
private data class Sharing(val owned: Boolean, val ownerName: String?, val sharedByMe: Boolean) {
    /**
     * The [name] as the household gave it: for a collection another account owns, without the owner's name that
     * Nextcloud appends in parentheses, and only when it is exactly that owner (design D2 of shared-list-names).
     */
    fun name(name: String?): String? {
        val suffix = ownerName?.let { " ($it)" } ?: return name
        val stripped = name?.removeSuffix(suffix)
        return if (stripped.isNullOrEmpty()) name else stripped
    }
}
