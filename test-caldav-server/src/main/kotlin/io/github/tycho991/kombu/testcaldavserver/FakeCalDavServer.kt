package io.github.tycho991.kombu.testcaldavserver

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import java.util.UUID

/**
 * A CalDAV server in memory, shaped like Nextcloud's (design D4 of caldav-client). It serves one account with a
 * principal at [PRINCIPAL], a calendar home at [HOME], task lists and event calendars, and objects whose ETags change
 * on every write. Writes are guarded like sabre/dav: `If-None-Match: *` and `If-Match` fail with `412`, also for an
 * `If-Match` on a missing object. As in Nextcloud 31, a write into a read-only collection fails with `404`, even
 * for a task the account can read, and a write into a missing collection passes the preconditions, then fails with
 * `404`.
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
     */
    public class Collection internal constructor(
        public val path: String,
        public var name: String,
        public var color: String?,
        public val components: Set<String>,
        public var writable: Boolean,
    ) {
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

    private val collections = linkedMapOf<String, Collection>()
    private val failures = mutableListOf<Pair<(RecordedRequest) -> Boolean, MockResponse>>()
    private var etags = 0

    /** Every request as `METHOD path`, in order. */
    public val log: MutableList<String> = mutableListOf()

    /** The bodies of every PUT, in order. */
    public val puts: MutableList<String> = mutableListOf()

    /** The collections by path. */
    public val stored: Map<String, Collection> get() = collections

    /** Adds a collection named [name] that accepts [components] and returns its path, ending with `/`. */
    public fun addCollection(
        name: String,
        components: Set<String> = setOf(VTODO),
        writable: Boolean = true,
        color: String? = "#0082C9",
        path: String = "$HOME${UUID.randomUUID()}/",
    ): String {
        collections[path] = Collection(path, name, color, components, writable)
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
            "REPORT" -> report(request, path)
            "PUT" -> put(request, path)
            "DELETE" -> delete(request, path)
            "MKCALENDAR" -> mkcalendar(request, path)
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
                    if (depth == "0") "" else collections.values.joinToString("") { collectionResponse(it) },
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
        val wanted = if (body.contains("calendar-multiget")) {
            HREF.findAll(body).map { it.groupValues[1].substringAfterLast('/') }.toList()
        } else {
            collection.objects.keys.toList()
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
        collections[path.withSlash()] = Collection(path.withSlash(), name, null, components, writable = true)
        return status(CREATED)
    }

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
            if (collection.writable) {
                append("<d:privilege><d:write/></d:privilege><d:privilege><d:write-content/></d:privilege>")
                append("<d:privilege><d:bind/></d:privilege><d:privilege><d:unbind/></d:privilege>")
            }
        }
        val color = collection.color?.let { "<x1:calendar-color>$it</x1:calendar-color>" }.orEmpty()
        return response(
            collection.path,
            "<d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>" +
                "<d:displayname>${escape(collection.name)}</d:displayname>$color" +
                "<cal:supported-calendar-component-set>$components</cal:supported-calendar-component-set>" +
                "<cs:getctag>ctag-${collection.tag}</cs:getctag>" +
                "<d:sync-token>${HOME}sync/${collection.tag}</d:sync-token>" +
                "<d:current-user-privilege-set>$privileges</d:current-user-privilege-set>",
        )
    }

    private fun nextEtag(): String = "\"etag-${++etags}\""

    private fun String.withSlash(): String = if (endsWith('/')) this else "$this/"

    /** The URLs and constants of the fake account. */
    public companion object {
        /** The DAV root, as Nextcloud serves it. */
        public const val ROOT: String = "/remote.php/dav/"

        /** The account's principal. */
        public const val PRINCIPAL: String = "/remote.php/dav/principals/users/alex/"

        /** The account's calendar home. */
        public const val HOME: String = "/remote.php/dav/calendars/alex/"

        /** The component name of tasks. */
        public const val VTODO: String = "VTODO"

        /** The component name of events. */
        public const val VEVENT: String = "VEVENT"

        private const val CREATED = 201
        private const val NO_CONTENT = 204
        private const val NOT_FOUND = 404
        private const val METHOD_NOT_ALLOWED = 405
        private const val PRECONDITION_FAILED = 412
        private const val MULTI_STATUS = 207
        private val HREF = Regex("""<(?:[a-zA-Z]+:)?href>([^<]+)</(?:[a-zA-Z]+:)?href>""")
        private val DISPLAY_NAME = Regex("""<(?:[a-zA-Z]+:)?displayname>([^<]*)</(?:[a-zA-Z]+:)?displayname>""")
        private val COMPONENT = Regex("""<(?:[a-zA-Z]+:)?comp\s+name="([A-Z]+)"""")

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
                    """xmlns:cs="http://calendarserver.org/ns/" xmlns:x1="http://apple.com/ns/ical/">""" +
                    responses + "</d:multistatus>",
            ).build()

        private fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        private fun unescape(text: String): String =
            text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
    }
}
