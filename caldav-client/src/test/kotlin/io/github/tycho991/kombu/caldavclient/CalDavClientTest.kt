package io.github.tycho991.kombu.caldavclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Tasks 2.3 and 2.4 of caldav-client: task lists and tasks on a CalDAV server, with conflicts reported. */
class CalDavClientTest {
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private lateinit var credentials: NextcloudCredentials

    /** Rewrites the answers of the fake server, for answers it does not give itself. */
    private var rewrite: (RecordedRequest, MockResponse) -> MockResponse = { _, response -> response }

    @BeforeEach
    fun start() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = rewrite(request, server.dispatch(request))
        }
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private fun <T> NextcloudResult<T>.value(): T = (this as NextcloudResult.Success).value

    private fun task(uid: String, summary: String = "Milch"): String = VTodo.new(uid, summary).toIcs()

    private fun url(path: String): HttpUrl = web.url(path)

    private suspend fun list(name: String = "Einkauf"): TaskList {
        server.addCollection(name)
        return client.taskLists(credentials).value().single { it.name == name }
    }

    // 2.3: finding and creating task lists

    @Test
    fun `own and shared task lists are found, calendars for events are not`() = runTest {
        server.addCollection("Einkauf", color = "#0082C9")
        server.addCollection("Geteilt", writable = false, color = null)
        server.addCollection("Termine", components = setOf(FakeCalDavServer.VEVENT))

        val lists = client.taskLists(credentials).value().sortedBy { it.name }

        assertEquals(listOf("Einkauf", "Geteilt"), lists.map { it.name })
        assertEquals(listOf(true, false), lists.map { it.writable })
        assertEquals(0xFF0082C9.toInt(), lists[0].color)
        assertEquals(null, lists[1].color)
        assertTrue(lists.all { it.ctag != null && it.syncToken != null && it.href.encodedPath.endsWith("/") })
        assertTrue(web.takeRequest().headers["Authorization"].orEmpty().startsWith("Basic "))
    }

    @Test
    fun `an account without task lists finds none and no error`() = runTest {
        server.addCollection("Termine", components = setOf(FakeCalDavServer.VEVENT))

        assertEquals(NextcloudResult.Success(emptyList<TaskList>()), client.taskLists(credentials))
    }

    @Test
    fun `a new task list accepts tasks only and is found afterwards`() = runTest {
        val created = client.createTaskList(credentials, "Einkauf & <Drogerie>").value()

        val stored = server.stored.getValue(created.href.encodedPath)
        assertEquals("Einkauf & <Drogerie>", created.name)
        assertEquals("Einkauf & <Drogerie>", stored.name)
        assertEquals(setOf(FakeCalDavServer.VTODO), stored.components)
        assertTrue(created.writable)
        assertEquals(listOf(created), client.taskLists(credentials).value())
    }

    @Test
    fun `failures are mapped to results`() = runTest {
        server.addCollection("Einkauf")

        server.fail(401)
        assertEquals(NextcloudResult.Failure(NextcloudError.Unauthorized), client.taskLists(credentials))
        server.heal()
        server.fail(503)
        assertEquals(NextcloudResult.Failure(NextcloudError.Maintenance), client.taskLists(credentials))
        server.heal()
        server.fail(500) { it.url.encodedPath == FakeCalDavServer.HOME }
        assertEquals(NextcloudResult.Failure(NextcloudError.ServerError(500)), client.taskLists(credentials))
        server.heal()
        server.drop()
        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), client.taskLists(credentials))
        server.heal()

        assertEquals(1, client.taskLists(credentials).value().size)
    }

    @Test
    fun `answers that are no CalDAV are server errors`() = runTest {
        server.fail(200) { it.url.encodedPath == FakeCalDavServer.ROOT }
        val noMultiStatus = client.taskLists(credentials)
        server.heal()
        server.fail(207) { it.url.encodedPath == FakeCalDavServer.ROOT }
        val noPrincipal = client.taskLists(credentials)
        server.heal()
        server.fail(207) { it.url.encodedPath == FakeCalDavServer.PRINCIPAL }
        val noHome = client.createTaskList(credentials, "Einkauf")

        assertTrue((noMultiStatus as NextcloudResult.Failure).error is NextcloudError.ServerError)
        assertTrue((noPrincipal as NextcloudResult.Failure).error is NextcloudError.ServerError)
        assertTrue((noHome as NextcloudResult.Failure).error is NextcloudError.ServerError)
    }

    // 2.4: reading and writing tasks

    @Test
    fun `tasks are listed with their etags and fetched with the same etags`() = runTest {
        val list = list()
        val etags = (1..3).map { server.putObject(list.href.encodedPath, "t$it.ics", task("t$it", "Ding $it")) }

        val entries = client.taskEntries(credentials, list).value().sortedBy { it.href.encodedPath }
        val tasks = client.fetchTasks(credentials, list, entries.map { it.href }).value()

        assertEquals(etags, entries.map { it.etag })
        val fetched = tasks.sortedBy { it.href.encodedPath }
        assertEquals(entries.map { it.href to it.etag }, fetched.map { it.href to it.etag })
        assertEquals(
            setOf("Ding 1", "Ding 2", "Ding 3"),
            tasks.map { checkNotNull(VTodo.parse(it.ics)).summary }.toSet(),
        )
    }

    @Test
    fun `fetching more than fifty tasks takes batches and leaves out missing ones`() = runTest {
        val list = list()
        repeat(120) { server.putObject(list.href.encodedPath, "t$it.ics", task("t$it")) }
        val hrefs = (0 until 120).map { list.taskHref("t$it") } + list.taskHref("missing")

        val tasks = client.fetchTasks(credentials, list, hrefs).value()

        assertEquals(120, tasks.size)
        assertEquals(3, server.log.count { it == "REPORT ${list.href.encodedPath}" })
    }

    @Test
    fun `new tasks are created and changed with their etags`() = runTest {
        val list = list()
        val href = list.taskHref("kombu-1")

        val created = client.putTask(credentials, href, task("kombu-1"), Expected.New).value()
        val etag = checkNotNull((created as WriteResult.Written).etag)
        val changed = client.putTask(credentials, href, task("kombu-1", "Hafermilch"), Expected.Version(etag)).value()

        val stored = server.stored.getValue(list.href.encodedPath).objects.getValue("kombu-1.ics")
        assertEquals(WriteResult.Written(stored.etag), changed)
        assertEquals("Hafermilch", VTodo.parse(stored.ics)?.summary)
    }

    @Test
    fun `a task changed meanwhile is a conflict and stays as it is`() = runTest {
        val list = list()
        val read = server.putObject(list.href.encodedPath, "a.ics", task("a"))
        server.putObject(list.href.encodedPath, "a.ics", task("a", "Changed elsewhere"))

        val result = client.putTask(credentials, list.taskHref("a"), task("a", "Kombu"), Expected.Version(read))
        val deleted = client.deleteTask(credentials, list.taskHref("a"), read)

        assertEquals(NextcloudResult.Success(WriteResult.Conflict), result)
        assertEquals(NextcloudResult.Success(WriteResult.Conflict), deleted)
        val stored = server.stored.getValue(list.href.encodedPath).objects.getValue("a.ics")
        assertEquals("Changed elsewhere", VTodo.parse(stored.ics)?.summary)
    }

    @Test
    fun `creating a task at a taken address is a conflict`() = runTest {
        val list = list()
        server.putObject(list.href.encodedPath, "a.ics", task("a", "First"))

        val result = client.putTask(credentials, list.taskHref("a"), task("a", "Second"), Expected.New)

        assertEquals(NextcloudResult.Success(WriteResult.Conflict), result)
        val stored = server.stored.getValue(list.href.encodedPath).objects.getValue("a.ics")
        assertEquals("First", VTodo.parse(stored.ics)?.summary)
    }

    @Test
    fun `a task deleted meanwhile is gone`() = runTest {
        val list = list()
        val read = server.putObject(list.href.encodedPath, "a.ics", task("a"))
        server.removeObject(list.href.encodedPath, "a.ics")

        val changed = client.putTask(credentials, list.taskHref("a"), task("a"), Expected.Version(read))
        val deleted = client.deleteTask(credentials, list.taskHref("a"), read)

        assertEquals(NextcloudResult.Success(WriteResult.Gone), changed)
        assertEquals(NextcloudResult.Success(WriteResult.Gone), deleted)
        assertTrue(server.stored.getValue(list.href.encodedPath).objects.isEmpty())
    }

    @Test
    fun `plain 404 and 410 answers also mean gone`() = runTest {
        val list = list()
        val href = list.taskHref("a")

        server.fail(404) { it.method == "DELETE" }
        assertEquals(NextcloudResult.Success(WriteResult.Gone), client.deleteTask(credentials, href, "\"1\""))
        server.heal()
        server.fail(410) { it.method == "DELETE" }
        assertEquals(NextcloudResult.Success(WriteResult.Gone), client.deleteTask(credentials, href, "\"1\""))
    }

    @Test
    fun `a task with the expected version is deleted`() = runTest {
        val list = list()
        val etag = server.putObject(list.href.encodedPath, "a.ics", task("a"))

        val result = client.deleteTask(credentials, list.taskHref("a"), etag)

        assertEquals(NextcloudResult.Success(WriteResult.Written(null)), result)
        assertTrue(server.stored.getValue(list.href.encodedPath).objects.isEmpty())
    }

    @Test
    fun `a write answered without a strong etag leaves the etag to the next listing`() = runTest {
        val list = list()
        rewrite = { request, response ->
            when (request.url.encodedPath) {
                list.taskHref("a").encodedPath -> response.newBuilder().removeHeader("ETag").build()
                list.taskHref("b").encodedPath -> response.newBuilder().setHeader("ETag", "W/\"weak\"").build()
                else -> response
            }
        }

        val plain = client.putTask(credentials, list.taskHref("a"), task("a"), Expected.New)
        val weak = client.putTask(credentials, list.taskHref("b"), task("b"), Expected.New)

        assertEquals(NextcloudResult.Success(WriteResult.Written(null)), plain)
        assertEquals(NextcloudResult.Success(WriteResult.Written(null)), weak)
        assertEquals(2, client.taskEntries(credentials, list).value().size)
    }

    @Test
    fun `writes into a list shared read-only report it as read-only and change nothing`() = runTest {
        val path = server.addCollection("Geteilt", writable = false)
        val etag = server.putObject(path, "a.ics", task("a"))
        val shared = client.taskLists(credentials).value().single()

        val created = client.putTask(credentials, shared.taskHref("b"), task("b"), Expected.New)
        val changed = client.putTask(credentials, shared.taskHref("a"), task("a", "Kombu"), Expected.Version(etag))
        val deleted = client.deleteTask(credentials, shared.taskHref("a"), etag)

        assertEquals(listOf(WriteResult.ReadOnly), listOf(created, changed, deleted).map { it.value() }.distinct())
        assertEquals(setOf("a.ics"), server.stored.getValue(path).objects.keys)
        assertEquals("Milch", VTodo.parse(server.stored.getValue(path).objects.getValue("a.ics").ics)?.summary)
    }

    @Test
    fun `a 403 from other servers is read-only too`() = runTest {
        val list = list()
        server.fail(403) { it.method == "PUT" }

        val result = client.putTask(credentials, list.taskHref("a"), task("a"), Expected.New)

        assertEquals(NextcloudResult.Success(WriteResult.ReadOnly), result)
    }

    @Test
    fun `a write into a list that is gone reports gone`() = runTest {
        val list = TaskList(url("${FakeCalDavServer.HOME}gone/"), "Gone", null, null, null, true)

        val result = client.putTask(credentials, list.taskHref("a"), task("a"), Expected.New)

        assertEquals(NextcloudResult.Success(WriteResult.Gone), result)
    }

    @Test
    fun `the address of a new task lies in its list`() {
        val list = TaskList(url("/remote.php/dav/calendars/alex/einkauf/"), "Einkauf", null, null, null, true)

        assertEquals(url("/remote.php/dav/calendars/alex/einkauf/kombu-1.ics"), list.taskHref("kombu-1"))
    }
}
