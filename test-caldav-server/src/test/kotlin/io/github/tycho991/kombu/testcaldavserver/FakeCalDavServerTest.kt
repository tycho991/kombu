package io.github.tycho991.kombu.testcaldavserver

import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

/** Task 2.1 of caldav-client: the fake server answers like Nextcloud's CalDAV where Kombu depends on it. */
class FakeCalDavServerTest {
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val http = OkHttpClient()

    @BeforeEach
    fun start() {
        web.dispatcher = server
        web.start()
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private data class Answer(val code: Int, val body: String, val etag: String?)

    private fun call(method: String, path: String, body: String? = null, vararg headers: Pair<String, String>): Answer {
        val request = Request.Builder()
            .url(web.url(path))
            .method(method, body?.toRequestBody())
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        return http.newCall(request).execute().use { Answer(it.code, it.body.string(), it.header("ETag")) }
    }

    private val task =
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTODO\r\nUID:1\r\nSUMMARY:Milch\r\nEND:VTODO\r\nEND:VCALENDAR\r\n"

    @Test
    fun `discovery leads from the root to the principal, the home and its collections`() {
        val list = server.addCollection("Einkauf")
        server.addCollection("Termine", components = setOf(FakeCalDavServer.VEVENT), writable = false, color = null)

        assertTrue(call("PROPFIND", FakeCalDavServer.ROOT).body.contains(FakeCalDavServer.PRINCIPAL))
        assertTrue(call("PROPFIND", FakeCalDavServer.PRINCIPAL).body.contains("calendar-home-set"))
        val home = call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "1")

        assertEquals(207, home.code)
        assertTrue(home.body.contains(list))
        assertTrue(home.body.contains("""<cal:comp name="VTODO"/>"""))
        assertTrue(home.body.contains("Termine"))
        assertTrue(home.body.contains("<d:write/>"))
        assertFalse(call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "0").body.contains(list))
        assertEquals(404, call("PROPFIND", "/elsewhere/").code)
    }

    @Test
    fun `objects are listed with etags and fetched with their data`() {
        val list = server.addCollection("Einkauf")
        val etag = server.putObject(list, "a.ics", task)
        server.putObject(list, "b.ics", task.replace("Milch", "Brot & <Butter>"))

        val query = call("REPORT", list, "<cal:calendar-query/>", "Depth" to "1")
        val multiget = call(
            "REPORT",
            list,
            "<cal:calendar-multiget><d:href>${list}b.ics</d:href><d:href>${list}x.ics</d:href></cal:calendar-multiget>",
        )

        assertTrue(query.body.contains("${list}a.ics") && query.body.contains(etag))
        assertFalse(query.body.contains("calendar-data"))
        assertTrue(multiget.body.contains("Brot &amp; &lt;Butter&gt;"))
        assertTrue(multiget.body.contains("404 Not Found"))
        assertEquals(404, call("REPORT", "${FakeCalDavServer.HOME}missing/", "").code)
        assertEquals(
            etag,
            Regex("<d:getetag>([^<]+)</d:getetag>").find(call("PROPFIND", "${list}a.ics").body)?.groupValues?.get(1),
        )
        assertEquals(404, call("PROPFIND", "${list}x.ics").code)
    }

    @Test
    fun `writes are guarded by their etag like sabre dav`() {
        val list = server.addCollection("Einkauf")

        val created = call("PUT", "${list}a.ics", task, "If-None-Match" to "*")
        assertEquals(201, created.code)
        assertEquals(412, call("PUT", "${list}a.ics", task, "If-None-Match" to "*").code)
        assertEquals(412, call("PUT", "${list}a.ics", task, "If-Match" to "\"old\"").code)
        val updated = call("PUT", "${list}a.ics", task, "If-Match" to checkNotNull(created.etag))
        assertEquals(204, updated.code)
        assertNotEquals(created.etag, updated.etag)
        assertEquals(412, call("PUT", "${list}gone.ics", task, "If-Match" to "\"any\"").code)

        assertEquals(412, call("DELETE", "${list}a.ics", null, "If-Match" to checkNotNull(created.etag)).code)
        assertEquals(204, call("DELETE", "${list}a.ics", null, "If-Match" to checkNotNull(updated.etag)).code)
        assertEquals(404, call("DELETE", "${list}a.ics").code)
        assertEquals(2, server.puts.size)
    }

    @Test
    fun `read-only collections refuse writes with 404 like Nextcloud and unknown places fail`() {
        val shared = server.addCollection("Geteilt", writable = false)
        val etag = server.putObject(shared, "a.ics", task)

        assertEquals(404, call("PUT", "${shared}b.ics", task).code)
        assertEquals(404, call("PUT", "${shared}a.ics", task, "If-Match" to etag).code)
        assertEquals(404, call("DELETE", "${shared}a.ics", null, "If-Match" to etag).code)
        assertEquals(207, call("PROPFIND", "${shared}a.ics").code)
        assertEquals(404, call("PUT", "${FakeCalDavServer.HOME}nowhere/a.ics", task, "If-None-Match" to "*").code)
        assertEquals(412, call("PUT", "${FakeCalDavServer.HOME}nowhere/a.ics", task, "If-Match" to "\"x\"").code)
        assertEquals(404, call("DELETE", "${FakeCalDavServer.HOME}nowhere/a.ics").code)
        assertEquals(405, call("POST", shared, "x").code)
    }

    @Test
    fun `a read-only collection grants write-properties only with the Nextcloud properties`() {
        val shared = server.addCollection("Geteilt", writable = false)
        val privileges = {
            call("PROPFIND", shared, null, "Depth" to "0").body.substringAfter("current-user-privilege-set")
        }

        assertTrue(privileges().contains("<d:write-properties/>"))
        assertFalse(privileges().contains("<d:write-content/>"))
        server.nextcloud = false
        assertTrue(privileges().contains("<d:read/>"))
        assertFalse(privileges().contains("<d:write-properties/>"))
    }

    @Test
    fun `mkcalendar creates a collection with the given name and components`() {
        val path = "${FakeCalDavServer.HOME}neu/"
        val body = """<cal:mkcalendar><d:set><d:prop><d:displayname>Einkauf</d:displayname>""" +
            """<cal:supported-calendar-component-set><cal:comp name="VTODO"/>""" +
            """</cal:supported-calendar-component-set>""" +
            """</d:prop></d:set></cal:mkcalendar>"""

        assertEquals(201, call("MKCALENDAR", path, body).code)
        assertEquals("Einkauf", server.stored.getValue(path).name)
        assertEquals(setOf("VTODO"), server.stored.getValue(path).components)
        assertEquals(405, call("MKCALENDAR", path, body).code)
        assertEquals(405, call("MKCALENDAR", "/elsewhere/", body).code)
        assertEquals(201, call("MKCALENDAR", "${FakeCalDavServer.HOME}leer", "").code)
        assertEquals(setOf("VEVENT", "VTODO"), server.stored.getValue("${FakeCalDavServer.HOME}leer/").components)
    }

    @Test
    fun `changes by another client move the etag and the ctag`() {
        val list = server.addCollection("Einkauf")
        val first = server.putObject(list, "a.ics", task)
        val tag = server.stored.getValue(list).tag

        val second = server.putObject(list, "a.ics", task)
        server.removeObject(list, "a.ics")

        assertNotEquals(first, second)
        assertEquals(tag + 2, server.stored.getValue(list).tag)
        assertTrue(server.stored.getValue(list).objects.isEmpty())
        server.removeCollection(list)
        assertFalse(call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "1").body.contains(list))
    }

    @Test
    fun `failures are injected until healed`() {
        server.fail(401) { it.method == "PROPFIND" }
        assertEquals(401, call("PROPFIND", FakeCalDavServer.ROOT).code)
        server.drop()
        assertThrows(IOException::class.java) { call("REPORT", FakeCalDavServer.HOME, "") }
        server.heal()

        assertEquals(207, call("PROPFIND", FakeCalDavServer.ROOT).code)
        assertTrue(server.log.first().startsWith("PROPFIND"))
    }

    private fun event(start: String, end: String? = "DTEND:20261207T190000Z", extra: String = ""): String =
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:e\r\n$start\r\n" +
            (end?.let { "$it\r\n" } ?: "") + extra + "SUMMARY:Linsensuppe\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

    private fun query(collection: String, start: String, end: String): String = call(
        "REPORT",
        collection,
        """<cal:calendar-query><cal:filter><cal:comp-filter name="VCALENDAR"><cal:comp-filter name="VEVENT">""" +
            """<cal:time-range start="$start" end="$end"/></cal:comp-filter></cal:comp-filter></cal:filter>""" +
            "</cal:calendar-query>",
        "Depth" to "1",
    ).body

    @Test
    fun `a time range lists only the events that overlap it`() {
        val plan = server.addCollection("Essensplan", components = setOf(FakeCalDavServer.VEVENT))
        server.putObject(plan, "utc.ics", event("DTSTART:20261207T183000Z"))
        server.putObject(
            plan,
            "zone.ics",
            event("DTSTART;TZID=Europe/Berlin:20261208T183000", "DTEND;TZID=Europe/Berlin:20261208T190000"),
        )
        server.putObject(plan, "day.ics", event("DTSTART;VALUE=DATE:20261212", "DTEND;VALUE=DATE:20261213"))
        server.putObject(plan, "floating.ics", event("DTSTART:20261209T120000", null))
        server.putObject(plan, "old.ics", event("DTSTART:20261101T183000Z", "DTEND:20261101T190000Z"))
        server.putObject(plan, "weekly.ics", event("DTSTART:20251205T180000Z", null, "RRULE:FREQ=WEEKLY\r\n"))
        server.putObject(
            plan,
            "ended.ics",
            event("DTSTART:20251205T180000Z", null, "RRULE:FREQ=WEEKLY;UNTIL=20260101T000000Z\r\n"),
        )
        server.putObject(plan, "task.ics", task)

        val week = query(plan, "20261207T000000Z", "20261214T000000Z")

        listOf("utc", "zone", "day", "floating", "weekly").forEach { assertTrue(week.contains("$plan$it.ics"), it) }
        listOf("old", "ended", "task").forEach { assertFalse(week.contains("$plan$it.ics"), it) }
        assertFalse(query(plan, "20261213T000000Z", "20261214T000000Z").contains("${plan}day.ics"))
    }

    @Test
    fun `the owner's description is shared and a sharee's is kept for the sharee`() {
        val own = server.addCollection("Essensplan", components = setOf(FakeCalDavServer.VEVENT))
        val shared = server.addCollection(
            "Plan",
            components = setOf(FakeCalDavServer.VEVENT),
            owner = "/remote.php/dav/principals/users/sam/",
            description = "Kombu: 08:00, 12:30, 18:30",
        )
        val patch = { text: String ->
            """<d:propertyupdate xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav"><d:set><d:prop>""" +
                "<cal:calendar-description>$text</cal:calendar-description></d:prop></d:set></d:propertyupdate>"
        }
        val tag = server.stored.getValue(own).tag

        assertEquals(207, call("PROPPATCH", own, patch("Reste &amp; mehr")).code)
        assertEquals(207, call("PROPPATCH", shared, patch("Mine")).code)
        val home = call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "1").body

        assertEquals("Reste & mehr", server.stored.getValue(own).description)
        assertEquals(tag + 1, server.stored.getValue(own).tag)
        assertEquals("Kombu: 08:00, 12:30, 18:30", server.stored.getValue(shared).description)
        assertTrue(home.contains("<cal:calendar-description>Mine</cal:calendar-description>"))
        assertTrue(home.contains("<d:owner><d:href>/remote.php/dav/principals/users/sam/</d:href></d:owner>"))
        assertTrue(home.contains("<d:owner><d:href>${FakeCalDavServer.PRINCIPAL}</d:href></d:owner>"))
        assertEquals(404, call("PROPPATCH", "${FakeCalDavServer.HOME}none/", patch("x")).code)
        assertEquals(400, call("PROPPATCH", own, "<d:propertyupdate/>").code)
    }

    /** Task 2.1 of shared-list-names: owners, owner names, share lists and the owner suffix, as in Nextcloud. */
    @Test
    fun `collections report their owner's name, own ones their sharees, shared ones the owner suffix`() {
        server.addCollection("Drogerie", path = "${FakeCalDavServer.HOME}drogerie/")
        server.addCollection(
            "Haushalt",
            path = "${FakeCalDavServer.HOME}haushalt/",
            shares = listOf(FakeCalDavServer.Share("principals/groups/family")),
        )
        server.addCollection(
            "Einkauf",
            path = "${FakeCalDavServer.HOME}einkauf_shared_by_sam/",
            owner = SAM,
            ownerName = "Sam",
        )
        val home = call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "1").body
        val drogerie = home.answerFor("drogerie/")
        val haushalt = home.answerFor("haushalt/")
        val einkauf = home.answerFor("einkauf_shared_by_sam/")

        assertTrue(home.contains("""xmlns:oc="http://owncloud.org/ns""""))
        assertTrue(home.contains("""xmlns:nc="http://nextcloud.com/ns""""))
        assertTrue(drogerie.contains("<d:displayname>Drogerie</d:displayname>"))
        assertTrue(drogerie.contains("<nc:owner-displayname>Alex</nc:owner-displayname>"))
        assertTrue(drogerie.contains("<oc:invite></oc:invite>"))
        assertTrue(haushalt.contains("<oc:user><d:href>principal:principals/groups/family</d:href>"))
        assertTrue(einkauf.contains("<d:displayname>Einkauf (Sam)</d:displayname>"))
        assertTrue(einkauf.contains("<d:owner><d:href>$SAM</d:href></d:owner>"))
        assertTrue(einkauf.contains("<nc:owner-displayname>Sam</nc:owner-displayname>"))
        assertFalse(einkauf.contains("oc:invite"))
    }

    @Test
    fun `without the Nextcloud properties a shared collection keeps its name and only reports its owner`() {
        server.addCollection("Einkauf", path = "${FakeCalDavServer.HOME}einkauf/", owner = SAM, ownerName = "Sam")
        server.addCollection("Ohne Besitzer", path = "${FakeCalDavServer.HOME}ohne/", owner = null)
        server.nextcloud = false

        val home = call("PROPFIND", FakeCalDavServer.HOME, null, "Depth" to "1").body

        assertTrue(home.answerFor("einkauf/").contains("<d:displayname>Einkauf</d:displayname>"))
        assertTrue(home.answerFor("einkauf/").contains("<d:owner><d:href>$SAM</d:href></d:owner>"))
        assertFalse(home.contains("nc:owner-displayname"))
        assertFalse(home.contains("oc:invite"))
        assertFalse(home.answerFor("ohne/").contains("d:owner"))
    }

    /** Task 2.1 of list-sharing: `oc:share` POSTs and share lists with access levels and names, as in Nextcloud. */
    @Test
    fun `the owner adds, changes and removes shares, which the share list reports with their access`() {
        server.directory += FakeCalDavServer.Principal("principals/users/kim", "Kim")
        server.directory += FakeCalDavServer.Principal("principals/groups/family", "Family")
        val own = server.addCollection("Einkauf", path = "${FakeCalDavServer.HOME}einkauf/")
        val foreign = server.addCollection("Fremd", path = "${FakeCalDavServer.HOME}fremd/", owner = SAM)

        val kim = "<d:href>principal:principals/users/kim</d:href>"
        val added = call("POST", own, share("<o:set>$kim<o:read-write/></o:set>"))
        call("POST", own, share("<o:set><d:href>principal:principals/groups/family</d:href></o:set>"))
        val invite = call("PROPFIND", own, null, "Depth" to "0").body

        assertEquals(200, added.code)
        assertEquals(
            listOf(
                FakeCalDavServer.Share("principals/users/kim", readWrite = true),
                FakeCalDavServer.Share("principals/groups/family", readWrite = false),
            ),
            server.stored.getValue(own).shares,
        )
        assertTrue(
            invite.contains(
                "<oc:user><d:href>principal:principals/users/kim</d:href><oc:common-name>Kim</oc:common-name>" +
                    "<oc:invite-accepted/><oc:access><oc:read-write/></oc:access></oc:user>",
            ),
        )
        assertTrue(invite.contains("principals/groups/family</d:href><oc:common-name>Family</oc:common-name>"))
        assertTrue(invite.contains("Family</oc:common-name><oc:invite-accepted/><oc:access><oc:read/>"))

        call("POST", own, share("<o:remove>$kim</o:remove>"))
        assertEquals(listOf("principals/groups/family"), server.stored.getValue(own).shares.map { it.principal })
        val unknown = call("POST", own, share("<o:set><d:href>principal:principals/users/nobody</d:href></o:set>"))
        assertEquals(200, unknown.code)
        assertEquals(listOf("principals/groups/family"), server.stored.getValue(own).shares.map { it.principal })
        assertEquals(403, call("POST", foreign, share("<o:set>$kim</o:set>")).code)
        assertEquals(5, server.posts.size)
    }

    @Test
    fun `the principal search finds users and groups by display or login name, the account included`() {
        server.directory += FakeCalDavServer.Principal("principals/users/alexandra", "Alexandra")
        server.directory += FakeCalDavServer.Principal("principals/users/kim", "Kim Alexis")
        server.directory += FakeCalDavServer.Principal("principals/groups/alex-fans", "Alex fans")
        server.directory += FakeCalDavServer.Principal("principals/users/sam", "Sam")

        val found = call("REPORT", FakeCalDavServer.PRINCIPALS, search("alex"), "Depth" to "0").body
        val none = call("REPORT", FakeCalDavServer.PRINCIPALS, search("zzz"), "Depth" to "0").body

        assertEquals(
            listOf("users/alex/", "users/alexandra/", "users/kim/", "groups/alex-fans/"),
            PRINCIPAL_HREF.findAll(found).map { it.groupValues[1] }.toList(),
        )
        assertTrue(found.contains("<d:displayname>Alex fans</d:displayname><cal:calendar-user-type>GROUP"))
        assertTrue(found.contains("<d:displayname>Kim Alexis</d:displayname><cal:calendar-user-type>INDIVIDUAL"))
        assertFalse(none.contains("<d:response>"))
    }

    private fun share(change: String): String =
        """<o:share xmlns:d="DAV:" xmlns:o="http://owncloud.org/ns">$change</o:share>"""

    private fun search(text: String): String =
        """<d:principal-property-search xmlns:d="DAV:" test="anyof"><d:property-search><d:prop><d:displayname/>""" +
            """</d:prop><d:match>$text</d:match></d:property-search><d:prop><d:displayname/></d:prop>""" +
            """<d:apply-to-principal-collection-set/></d:principal-property-search>"""

    /** The `d:response` of the collection whose path ends with [path]. */
    private fun String.answerFor(path: String): String =
        split("<d:response>").single { it.startsWith("<d:href>${FakeCalDavServer.HOME}$path</d:href>") }

    private companion object {
        val PRINCIPAL_HREF = Regex("<d:href>/remote.php/dav/principals/([^<]+)</d:href>")
        const val SAM = "/remote.php/dav/principals/users/sam/"
    }
}
