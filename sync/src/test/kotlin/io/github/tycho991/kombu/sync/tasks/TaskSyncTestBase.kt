package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskListPurpose
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** A task sync engine against a [FakeCalDavServer] and an [InMemoryTaskStore], on the plain JVM (design D14). */
abstract class TaskSyncTestBase {
    protected val server = FakeCalDavServer()
    protected val store = InMemoryTaskStore()
    protected val credentialsState = InMemoryCredentialsState()
    protected val clock: Clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC)
    protected var signedIn = true
    protected lateinit var engine: TaskSyncEngine

    /** Rewrites the fake server's answers, for answers it does not give itself. */
    protected var rewrite: (RecordedRequest, MockResponse) -> MockResponse = { _, response -> response }

    /** The display name of the account, for the chore sync. */
    protected open val displayName: DisplayNameSource? = null

    /** The engine's time in epoch milliseconds. */
    protected open val millis: () -> Long = { 7_000L }
    private val web = MockWebServer()
    private lateinit var credentials: NextcloudCredentials

    @Before
    fun startServer() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = rewrite(request, server.dispatch(request))
        }
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
        engine = engineFor(store)
    }

    /** An engine for [store], such as the one of a second device. */
    protected fun engineFor(store: InMemoryTaskStore): TaskSyncEngine {
        // Without retries, a dropped connection fails exactly the request it was meant for.
        val client = CalDavClient(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
        return TaskSyncEngine(
            client,
            store,
            credentialsState,
            { credentials.takeIf { signedIn } },
            displayName,
            { ZoneOffset.UTC },
            millis,
        )
    }

    @After
    fun stopServer() {
        web.close()
    }

    /** Runs a task sync and returns only the requests it sent. */
    protected suspend fun sync(): Pair<SyncResult, List<String>> {
        val before = server.log.size
        val result = engine.run()
        return result to server.log.drop(before)
    }

    /** A list on the server, chosen in Kombu; returns its server path and the local list. */
    protected fun shared(
        name: String = "Einkauf",
        writable: Boolean = true,
        purpose: TaskListPurpose = TaskListPurpose.SHOPPING,
    ): Pair<String, LocalTaskList> {
        val path = server.addCollection(name, writable = writable)
        return path to chosen(store, path, name, writable, purpose)
    }

    /** Chooses the server list at [path] in [store]. */
    protected fun chosen(
        store: InMemoryTaskStore,
        path: String,
        name: String,
        writable: Boolean = true,
        purpose: TaskListPurpose = TaskListPurpose.SHOPPING,
    ): LocalTaskList = store.addList(
        LocalTaskList(
            href = web.url(path).toString(),
            name = name,
            color = null,
            writable = writable,
            purpose = purpose,
        ),
    )

    protected fun ics(uid: String, summary: String): String = VTodo.new(uid, summary, clock).toIcs()

    protected fun href(path: String, uid: String): String = web.url("$path$uid.ics").toString()

    /** The server's current task [uid] in [path]. */
    protected fun onServer(path: String, uid: String): VTodo? =
        server.stored.getValue(path).objects["$uid.ics"]?.let { VTodo.parse(it.ics) }

    protected fun etagOnServer(path: String, uid: String): String =
        server.stored.getValue(path).objects.getValue("$uid.ics").etag

    /** Edits the task's shown version as the user would. */
    protected fun edit(task: LocalTask, change: VTodo.() -> Unit) {
        val todo = checkNotNull(VTodo.parse(checkNotNull(task.shown), clock)).apply(change)
        val state = if (task.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
        store.edit(task, task.copy(local = todo.toIcs(), state = state, localChangeAt = 1))
    }

    protected fun summaryOf(task: LocalTask?): String? = task?.shown?.let { VTodo.parse(it)?.summary }

    protected companion object {
        fun isPut(request: RecordedRequest): Boolean = request.method == "PUT"

        const val REPORT = "REPORT"
    }
}
