package io.github.tycho991.kombu.testcaldavserver

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * A CalDAV server in memory, shaped like Nextcloud's (design D4 of caldav-client). It serves one account with a
 * principal at [PRINCIPAL], a calendar home at [HOME], task lists and event calendars, and objects whose ETags change
 * on every write. Writes are guarded like sabre/dav: `If-None-Match: *` and `If-Match` fail with `412`, also for an
 * `If-Match` on a missing object. As in Nextcloud 31, a write into a read-only collection fails with `404`, even
 * for a task the account can read, and a write into a missing collection passes the preconditions, then fails with
 * `404`.
 *
 * Event calendars answer calendar-queries with a time range, and their description can be changed with PROPPATCH
 * (design D10 of meal-plan). As in Nextcloud, a description that an account sets on a calendar another account owns
 * is kept for that account only, and every collection reports its owner.
 *
 * As Nextcloud, every collection also reports its owner's display name (`nc:owner-displayname`), an own collection the
 * accounts and groups it is shared with (`oc:invite`), and a collection another account owns its name with that
 * owner's display name appended in parentheses (design D1 and D2 of shared-list-names). A read-only collection, such
 * as Nextcloud's contact birthdays calendar, grants `write-properties` but not `write-content`. [nextcloud] turns these
 * Nextcloud properties and that privilege off, for a server that only speaks CalDAV.
 *
 * As Nextcloud's CalDAV sharing (design D1 of list-sharing), an own collection takes `oc:share` POSTs that add, change
 * or remove shares, and the principals collection at [PRINCIPALS] answers a `principal-property-search` with the users
 * and groups of [directory] whose display name or login name contains the searched text. As in Nextcloud, the search
 * also finds the account itself and names each principal by its percent-encoded path, and a share with a principal
 * that is not in [directory] is skipped while the POST still succeeds.
 *
 * Tests add and change collections and objects directly, as another client would, and inject failures.
 */
// A fake server answers every method and keeps its own state, so it has more functions than a usual class.
@Suppress("TooManyFunctions")
public class FakeCalDavServer : Dispatcher() {
    /**
     * A collection in the calendar home.
     *
     * @property path the collection's path, ending with `/`.
     * @property name its display name.
     * @property color its color as `#RRGGBB`, or `null` when it has none.
     * @property components the component names it accepts, such as [VTODO].
     * @property writable whether the account may write to it; a shared list may be read-only.
     * @property owner the principal of the account that owns it; [PRINCIPAL] for the account's own collections, or
     *   `null` when the server reports no owner.
     * @property ownerName the display name of the owner, or `null` when the server reports none.
     */
    public class Collection internal constructor(
        public val path: String,
        public var name: String,
        public var color: String?,
        public val components: Set<String>,
        public var writable: Boolean,
        public val owner: String? = PRINCIPAL,
        public val ownerName: String? = ACCOUNT_NAME,
    ) {
        /** The accounts and groups the account shared this collection with; only an own collection reports them. */
        public val shares: MutableList<Share> = mutableListOf()

        /** The description every account sees, or `null` when it has none. */
        public var description: String? = null

        /** The description this account set on a collection it does not own, which only it sees. */
        public var personalDescription: String? = null

        /** The objects by file name, with their ETag and iCalendar text. */
        public val objects: MutableMap<String, StoredObject> = linkedMapOf()
        internal var tag: Int = 1
    }

    /**
     * A stored calendar object.
     *
     * @property etag its current ETag, with quotes.
     * @property ics its iCalendar text.
     */
    public data class StoredObject(val etag: String, val ics: String)

    /**
     * A share of a collection.
     *
     * @property principal the principal it is shared with, relative to the DAV root, such as `principals/users/sam` or
     *   `principals/groups/family`.
     * @property readWrite whether they may write; `false` for a read-only share.
     */
    public data class Share(val principal: String, val readWrite: Boolean = true)

    /**
     * A user or group of the server.
     *
     * @property principal its principal relative to the DAV root as Nextcloud stores it, such as `principals/users/sam`
     *   or `principals/groups/Family+Members`: a group's id is form-encoded, a user's login name is not.
     * @property displayName its display name.
     */
    public data class Principal(val principal: String, val displayName: String) {
        /** The login name of a user, or the id of a group: the last segment of [principal]. */
        val login: String get() = principal.substringAfterLast('/')
    }

    private val collections = linkedMapOf<String, Collection>()
    private val failures = mutableListOf<Pair<(RecordedRequest) -> Boolean, MockResponse>>()
    private var etags = 0

    /** Every request as `METHOD path`, in order. */
    public val log: MutableList<String> = mutableListOf()

    /** The bodies of every PUT, in order. */
    public val puts: MutableList<String> = mutableListOf()

    /** The bodies of every POST, in order. */
    public val posts: MutableList<String> = mutableListOf()

    /** The users and groups of the server, the account itself first. */
    public val directory: MutableList<Principal> = mutableListOf(Principal("principals/users/alex", ACCOUNT_NAME))

    /** The collections by path. */
    public val stored: Map<String, Collection> get() = collections

    /**
     * Whether collections report Nextcloud's properties: owner display names, share lists, the owner suffix and
     * `write-properties` on read-only collections.
     */
    public var nextcloud: Boolean = true

    /** Adds a collection named [name] that accepts [components] and returns its path, ending with `/`. */
    public fun addCollection(
        name: String,
        components: Set<String> = setOf(VTODO),
        writable: Boolean = true,
        color: String? = "#0082C9",
        path: String = "$HOME${UUID.randomUUID()}/",
        owner: String? = PRINCIPAL,
        description: String? = null,
        ownerName: String? = if (owner == PRINCIPAL) ACCOUNT_NAME else null,
        shares: List<Share> = emptyList(),
    ): String {
        collections[path] = Collection(path, name, color, components, writable, owner, ownerName).also {
            it.description = description
            it.shares += shares
        }
        return path
    }

    /** Stores [ics] as the object [file] in the [collection], as another client would; returns the ETag. */
    public fun putObject(collection: String, file: String, ics: String): String {
        val target = collections.getValue(collection)
        val etag = nextEtag()
        target.objects[file] = StoredObject(etag, ics)
        target.tag++
        return etag
    }

    /** Removes the object [file] of the collection at [collection], as another client would. */
    public fun removeObject(collection: String, file: String) {
        val target = collections.getValue(collection)
        target.objects.remove(file)
        target.tag++
    }

    /** Removes the collection at [collection] with its objects, as when its owner deletes or unshares it. */
    public fun removeCollection(collection: String) {
        collections.remove(collection)
    }

    /** The status line PROPPATCH reports for the description, such as `HTTP/1.1 403 Forbidden`; `null` to accept. */
    public var refusedProperty: String? = null

    /** The paths the listing of the calendar home leaves out, as when a share is withdrawn for a while. */
    public val unlisted: MutableSet<String> = mutableSetOf()

    /** Answers requests matching [matches] with [status] until [heal]. */
    public fun fail(status: Int, matches: (RecordedRequest) -> Boolean = { true }) {
        failures += matches to MockResponse.Builder().code(status).body("").build()
    }

    /** Drops the connection for requests matching [matches] until [heal]. */
    public fun drop(matches: (RecordedRequest) -> Boolean = { true }) {
        failures += matches to MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
    }

    /** Ends every injected failure. */
    public fun heal() {
        failures.clear()
    }

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        log += "${request.method} $path"
        failures.firstOrNull { it.first(request) }?.let { return it.second }
        return when (request.method) {
            "PROPFIND" -> propfind(request, path)
            "REPORT" -> if (path == PRINCIPALS) principalSearch(request) else report(request, path)
            "PUT" -> put(request, path)
            "DELETE" -> delete(request, path)
            "MKCALENDAR" -> mkcalendar(request, path)
            "PROPPATCH" -> proppatch(request, path)
            "POST" -> post(request, path)
            else -> status(METHOD_NOT_ALLOWED)
        }
    }

    private fun propfind(request: RecordedRequest, path: String): MockResponse {
        val depth = request.headers["Depth"] ?: "0"
        val (collection, file) = locate(path)
        return when {
            path == ROOT -> multiStatus(
                response(ROOT, "<d:current-user-principal><d:href>$PRINCIPAL</d:href></d:current-user-principal>"),
            )

            path == PRINCIPAL -> multiStatus(
                response(PRINCIPAL, "<cal:calendar-home-set><d:href>$HOME</d:href></cal:calendar-home-set>"),
            )

            path == HOME -> multiStatus(
                response(HOME, "<d:resourcetype><d:collection/></d:resourcetype>") +
                    if (depth == "0") {
                        ""
                    } else {
                        collections.values.filter { it.path !in unlisted }.joinToString("") { collectionResponse(it) }
                    },
            )

            collection != null && file == null -> multiStatus(collectionResponse(collection))

            collection != null && file != null -> collection.objects[file]?.let {
                multiStatus(response(path, "<d:getetag>${it.etag}</d:getetag>"))
            } ?: status(NOT_FOUND)

            else -> status(NOT_FOUND)
        }
    }

    private fun report(request: RecordedRequest, path: String): MockResponse {
        val collection = collections[path] ?: return status(NOT_FOUND)
        val body = request.body?.utf8().orEmpty()
        val range = TIME_RANGE.find(body)?.let { utc(it.groupValues[1]) to utc(it.groupValues[2]) }
        val wanted = if (body.contains("calendar-multiget")) {
            HREF.findAll(body).map { it.groupValues[1].substringAfterLast('/') }.toList()
        } else {
            collection.objects.filterValues { range?.let { (from, to) -> overlaps(it.ics, from, to) } ?: true }
                .keys.toList()
        }
        val withData = body.contains("calendar-multiget")
        val responses = wanted.joinToString("") { file ->
            val item = collection.objects[file]
            when {
                item == null ->
                    "<d:response><d:href>${path}$file</d:href><d:status>HTTP/1.1 404 Not Found</d:status></d:response>"

                withData -> response(
                    "${path}$file",
                    "<d:getetag>${item.etag}</d:getetag><cal:calendar-data>${escape(item.ics)}</cal:calendar-data>",
                )

                else -> response("${path}$file", "<d:getetag>${item.etag}</d:getetag>")
            }
        }
        return multiStatus(responses)
    }

    private fun put(request: RecordedRequest, path: String): MockResponse {
        val (collection, file) = locate(path)
        val existing = file?.let { collection?.objects?.get(it) }
        return when {
            collection == null || file == null -> precondition(request, null) ?: status(NOT_FOUND)
            !collection.writable -> status(NOT_FOUND)
            else -> precondition(request, existing) ?: store(collection, file, request.body?.utf8().orEmpty(), existing)
        }
    }

    private fun store(collection: Collection, file: String, ics: String, existing: StoredObject?): MockResponse {
        puts += ics
        val etag = nextEtag()
        collection.objects[file] = StoredObject(etag, ics)
        collection.tag++
        return MockResponse.Builder().code(
            if (existing == null) CREATED else NO_CONTENT,
        ).addHeader("ETag", etag).build()
    }

    private fun delete(request: RecordedRequest, path: String): MockResponse {
        val (collection, file) = locate(path)
        val existing = file?.let { collection?.objects?.get(it) }
        return when {
            collection == null || file == null -> status(NOT_FOUND)

            !collection.writable -> status(NOT_FOUND)

            else -> precondition(request, existing) ?: existing?.let {
                collection.objects.remove(file)
                collection.tag++
                status(NO_CONTENT)
            } ?: status(NOT_FOUND)
        }
    }

    private fun mkcalendar(request: RecordedRequest, path: String): MockResponse {
        if (!path.startsWith(HOME) || collections.containsKey(path.withSlash())) return status(METHOD_NOT_ALLOWED)
        val body = request.body?.utf8().orEmpty()
        val name = DISPLAY_NAME.find(body)?.groupValues?.get(1)?.let(::unescape)
            ?: path.trimEnd('/').substringAfterLast('/')
        val components = COMPONENT.findAll(body).map { it.groupValues[1] }.toSet().ifEmpty { setOf(VEVENT, VTODO) }
        val color = COLOR.find(body)?.groupValues?.get(1)
        collections[path.withSlash()] = Collection(path.withSlash(), name, color, components, writable = true)
        return status(CREATED)
    }

    /**
     * Sets the `calendar-description` of a collection. For a collection another account owns, the description is
     * kept for this account only, as Nextcloud keeps a sharee's changes.
     */
    private fun proppatch(request: RecordedRequest, path: String): MockResponse {
        val collection = collections[path.withSlash()]
        val description = DESCRIPTION.find(request.body?.utf8().orEmpty())?.groupValues?.get(1)?.let(::unescape)
        return when {
            collection == null -> status(NOT_FOUND)

            description == null -> status(BAD_REQUEST)

            refusedProperty != null -> multiStatus(
                "<d:response><d:href>${collection.path}</d:href><d:propstat><d:prop><cal:calendar-description/>" +
                    "</d:prop><d:status>$refusedProperty</d:status></d:propstat></d:response>",
            )

            else -> {
                if (collection.owner == PRINCIPAL) {
                    collection.description = description
                    collection.tag++
                } else {
                    collection.personalDescription = description
                }
                multiStatus(response(collection.path, "<cal:calendar-description/>"))
            }
        }
    }

    /** The users and groups whose display name or login name contains the searched text, as Nextcloud finds them. */
    private fun principalSearch(request: RecordedRequest): MockResponse {
        val text = MATCH.find(request.body?.utf8().orEmpty())?.groupValues?.get(1)?.let(::unescape).orEmpty()
        val found = directory.filter {
            text.isNotEmpty() && (it.displayName.contains(text, ignoreCase = true) || it.login.contains(text, true))
        }
        return multiStatus(
            found.joinToString("") {
                val type = if (it.principal.startsWith(USERS)) "INDIVIDUAL" else "GROUP"
                response(
                    "$ROOT${it.principal.split('/').joinToString("/", transform = ::encodeSegment)}/",
                    "<d:displayname>${escape(it.displayName)}</d:displayname>" +
                        "<cal:calendar-user-type>$type</cal:calendar-user-type>",
                )
            },
        )
    }

    /**
     * An `oc:share` POST on a collection: every `oc:set` adds a share or changes its access, read-write with
     * `oc:read-write`, and every `oc:remove` ends one. As in Nextcloud, only the owner may share; any other POST is
     * not supported.
     */
    private fun post(request: RecordedRequest, path: String): MockResponse {
        val collection = collections[path.withSlash()] ?: return status(NOT_FOUND)
        val body = request.body?.utf8().orEmpty()
        posts += body
        return when {
            !body.contains("share") -> status(METHOD_NOT_ALLOWED)

            collection.owner != PRINCIPAL -> status(FORBIDDEN)

            else -> {
                SET.findAll(body).forEach { set ->
                    val principal = shareePrincipal(set.groupValues[1])
                        ?.takeIf { found -> directory.any { it.principal == found } } ?: return@forEach
                    collection.shares.removeAll { it.principal == principal }
                    collection.shares += Share(principal, readWrite = set.groupValues[1].contains("read-write"))
                }
                REMOVE.findAll(body).mapNotNull { shareePrincipal(it.groupValues[1]) }.forEach { principal ->
                    collection.shares.removeAll { it.principal == principal }
                }
                collection.tag++
                status(OK)
            }
        }
    }

    /** A path segment percent-encoded as Sabre writes it in an href, with `%20` for a space and `%2B` for a plus. */
    private fun encodeSegment(segment: String): String = URLEncoder.encode(segment, Charsets.UTF_8).replace("+", "%20")

    /** The principal named by the `principal:` address in [element], relative to the DAV root. */
    private fun shareePrincipal(element: String): String? =
        HREF.find(element)?.groupValues?.get(1)?.removePrefix("principal:")?.trim('/')

    /** `412` when `If-None-Match: *` meets an object or `If-Match` does not match, also for a missing one. */
    private fun precondition(request: RecordedRequest, existing: StoredObject?): MockResponse? {
        val ifNoneMatch = request.headers["If-None-Match"]
        val ifMatch = request.headers["If-Match"]
        val failed = (ifNoneMatch == "*" && existing != null) || (ifMatch != null && existing?.etag != ifMatch)
        return if (failed) status(PRECONDITION_FAILED) else null
    }

    private fun locate(path: String): Pair<Collection?, String?> {
        collections[path.withSlash()]?.let { return it to null }
        val parent = path.substringBeforeLast('/') + "/"
        return collections[parent] to path.substringAfterLast('/').takeIf { it.isNotEmpty() }
    }

    private fun collectionResponse(collection: Collection): String {
        val components = collection.components.joinToString("") { """<cal:comp name="$it"/>""" }
        val privileges = buildString {
            append("<d:privilege><d:read/></d:privilege>")
            // Nextcloud lets the account change its own properties even of a read-only collection: the contact
            // birthdays calendar and read-only shares report read and write-properties, but not write-content.
            if (nextcloud || collection.writable) append("<d:privilege><d:write-properties/></d:privilege>")
            if (collection.writable) {
                append("<d:privilege><d:write/></d:privilege><d:privilege><d:write-content/></d:privilege>")
                append("<d:privilege><d:bind/></d:privilege><d:privilege><d:unbind/></d:privilege>")
            }
        }
        val color = collection.color?.let { "<x1:calendar-color>$it</x1:calendar-color>" }.orEmpty()
        val description = (collection.personalDescription ?: collection.description)
            ?.let { "<cal:calendar-description>${escape(it)}</cal:calendar-description>" }.orEmpty()
        val foreign = collection.owner != null && collection.owner != PRINCIPAL
        val name = collection.ownerName
            ?.takeIf { nextcloud && foreign }
            ?.let { "${collection.name} ($it)" }
            ?: collection.name
        val owner = collection.owner?.let { "<d:owner><d:href>$it</d:href></d:owner>" }.orEmpty()
        return response(
            collection.path,
            "<d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>" +
                "<d:displayname>${escape(name)}</d:displayname>$color$description$owner" +
                nextcloudProperties(collection, foreign) +
                "<cal:supported-calendar-component-set>$components</cal:supported-calendar-component-set>" +
                "<cs:getctag>ctag-${collection.tag}</cs:getctag>" +
                "<d:sync-token>${HOME}sync/${collection.tag}</d:sync-token>" +
                "<d:current-user-privilege-set>$privileges</d:current-user-privilege-set>",
        )
    }

    /** Nextcloud's owner display name and, for an own collection, its share list; nothing without [nextcloud]. */
    private fun nextcloudProperties(collection: Collection, foreign: Boolean): String = if (!nextcloud) {
        ""
    } else {
        val ownerName = collection.ownerName
            ?.let { "<nc:owner-displayname>${escape(it)}</nc:owner-displayname>" }.orEmpty()
        val invite = if (foreign) {
            ""
        } else {
            "<oc:invite>" + collection.shares.joinToString("") { share ->
                val commonName = directory.firstOrNull { it.principal == share.principal }
                    ?.let { "<oc:common-name>${escape(it.displayName)}</oc:common-name>" }.orEmpty()
                val access = if (share.readWrite) "<oc:read-write/>" else "<oc:read/>"
                "<oc:user><d:href>principal:${share.principal}</d:href>$commonName<oc:invite-accepted/>" +
                    "<oc:access>$access</oc:access></oc:user>"
            } + "</oc:invite>"
        }
        ownerName + invite
    }

    private fun nextEtag(): String = "\"etag-${++etags}\""

    private fun String.withSlash(): String = if (endsWith('/')) this else "$this/"

    /** The URLs and constants of the fake account. */
    public companion object {
        /** The DAV root, as Nextcloud serves it. */
        public const val ROOT: String = "/remote.php/dav/"

        /** The account's principal. */
        public const val PRINCIPAL: String = "/remote.php/dav/principals/users/alex/"

        /** The account's display name, which Nextcloud reports as the owner name of its own collections. */
        public const val ACCOUNT_NAME: String = "Alex"

        /** The account's calendar home. */
        public const val HOME: String = "/remote.php/dav/calendars/alex/"

        /** The principals collection, which answers the search of users and groups. */
        public const val PRINCIPALS: String = "/remote.php/dav/principals/"

        private const val USERS = "principals/users/"

        /** The component name of tasks. */
        public const val VTODO: String = "VTODO"

        /** The component name of events. */
        public const val VEVENT: String = "VEVENT"

        private const val OK = 200
        private const val BAD_REQUEST = 400
        private const val FORBIDDEN = 403
        private const val CREATED = 201
        private const val NO_CONTENT = 204
        private const val NOT_FOUND = 404
        private const val METHOD_NOT_ALLOWED = 405
        private const val PRECONDITION_FAILED = 412
        private const val MULTI_STATUS = 207
        private val HREF = Regex("""<(?:[a-zA-Z]+:)?href>([^<]+)</(?:[a-zA-Z]+:)?href>""")
        private val DISPLAY_NAME = Regex("""<(?:[a-zA-Z]+:)?displayname>([^<]*)</(?:[a-zA-Z]+:)?displayname>""")
        private val DESCRIPTION =
            Regex("""<(?:[a-zA-Z0-9]+:)?calendar-description[^>]*>([^<]*)</(?:[a-zA-Z0-9]+:)?calendar-description>""")
        private val TIME_RANGE = Regex("""time-range\s+start="([0-9TZ]+)"\s+end="([0-9TZ]+)"""")
        private val UTC_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
        private val LOCAL_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        private val DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE
        private val COLOR = Regex("""<(?:[a-zA-Z0-9]+:)?calendar-color>([^<]*)</(?:[a-zA-Z0-9]+:)?calendar-color>""")
        private val COMPONENT = Regex("""<(?:[a-zA-Z]+:)?comp\s+name="([A-Z]+)"""")
        private val MATCH = Regex("""<(?:[a-zA-Z0-9]+:)?match[^>]*>([^<]*)</(?:[a-zA-Z0-9]+:)?match>""")
        private val SET = Regex("""<(?:[a-zA-Z0-9]+:)?set>(.*?)</(?:[a-zA-Z0-9]+:)?set>""", RegexOption.DOT_MATCHES_ALL)
        private val REMOVE =
            Regex("""<(?:[a-zA-Z0-9]+:)?remove>(.*?)</(?:[a-zA-Z0-9]+:)?remove>""", RegexOption.DOT_MATCHES_ALL)

        private fun utc(text: String): Instant = LocalDateTime.parse(text, UTC_FORMAT).toInstant(ZoneOffset.UTC)

        /**
         * Whether the first VEVENT of [ics] overlaps the range from [start] to [end]. Start and end are read with
         * their `TZID`, as UTC or as dates; floating times count as UTC. A recurring event overlaps when it starts
         * before [end] and its `UNTIL`, if any, is not before [start]. Objects without an event never overlap.
         */
        internal fun overlaps(ics: String, start: Instant, end: Instant): Boolean {
            val event = ics.substringAfter("BEGIN:VEVENT", "").substringBefore("END:VEVENT")
            val lines = event.replace("\r\n ", "").replace("\n ", "").lines()
            val begin = lines.firstOrNull { it.startsWith("DTSTART") }?.let(::instant) ?: return false
            val rule = lines.firstOrNull { it.startsWith("RRULE:") }
            val finish = lines.firstOrNull { it.startsWith("DTEND") }?.let(::instant) ?: begin
            return if (rule != null) {
                val until = Regex("UNTIL=([0-9TZ]+)").find(rule)?.groupValues?.get(1)?.let { instant("X:$it") }
                begin < end && (until == null || until >= start)
            } else {
                begin < end && (finish > start || (finish == begin && begin >= start))
            }
        }

        private fun instant(line: String): Instant {
            val value = line.substringAfter(':').trim()
            val zone = Regex("TZID=([^;:]+)").find(line.substringBefore(':'))?.groupValues?.get(1)
            return when {
                value.length == DATE_LENGTH ->
                    LocalDate.parse(value, DATE_FORMAT).atStartOfDay(ZoneOffset.UTC).toInstant()

                value.endsWith('Z') -> utc(value)

                zone != null -> LocalDateTime.parse(value, LOCAL_FORMAT).atZone(ZoneId.of(zone)).toInstant()

                else -> LocalDateTime.parse(value, LOCAL_FORMAT).toInstant(ZoneOffset.UTC)
            }
        }

        private const val DATE_LENGTH = 8

        private fun status(code: Int): MockResponse = MockResponse.Builder().code(code).body("").build()

        private fun response(href: String, props: String): String =
            "<d:response><d:href>$href</d:href><d:propstat><d:prop>$props</d:prop>" +
                "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"

        private fun multiStatus(responses: String): MockResponse = MockResponse.Builder()
            .code(MULTI_STATUS)
            .addHeader("Content-Type", "application/xml; charset=utf-8")
            .body(
                """<?xml version="1.0" encoding="utf-8"?>""" +
                    """<d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" """ +
                    """xmlns:cs="http://calendarserver.org/ns/" xmlns:x1="http://apple.com/ns/ical/" """ +
                    """xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.com/ns">""" +
                    responses + "</d:multistatus>",
            ).build()

        private fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        private fun unescape(text: String): String =
            text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
    }
}
