package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.RecipeId
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.tasks.InMemoryCredentialsState
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A meal sync engine against a [FakeCalDavServer] and an [InMemoryMealStore], on the plain JVM. The clock stands on
 * Wednesday 2026-12-02 in Berlin, so the current week starts on Monday 2026-11-30.
 */
abstract class MealSyncTestBase {
    protected val server = FakeCalDavServer()
    protected val store = InMemoryMealStore()
    protected val credentialsState = InMemoryCredentialsState()
    protected val berlin: ZoneId = ZoneId.of("Europe/Berlin")
    protected var now: Instant = Instant.parse("2026-12-02T10:00:00Z")
    protected val clock: Clock get() = Clock.fixed(now, berlin)
    protected var signedIn = true

    /** What the recipe ids answer for local recipes; by default every recipe still waits for its upload. */
    protected val recipes = mutableMapOf<Long, RecipeId>()
    protected lateinit var engine: MealSyncEngine
    protected lateinit var baseUrl: HttpUrl

    /** Rewrites the fake server's answers, for answers it does not give itself. */
    protected var rewrite: (RecordedRequest, MockResponse) -> MockResponse = { _, response -> response }
    protected val web = MockWebServer()
    private lateinit var credentials: NextcloudCredentials
    private lateinit var client: CalDavClient

    @Before
    fun startServer() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = rewrite(request, server.dispatch(request))
        }
        web.start()
        baseUrl = web.url("/")
        credentials = NextcloudCredentials(ServerAddress.of(baseUrl), "alex", "app-password")
        // Without retries, a dropped connection fails exactly the request it was meant for.
        client = CalDavClient(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
        engine = engine()
    }

    /** An engine that reads [now] when it runs. */
    protected fun engine(): MealSyncEngine = MealSyncEngine(
        client,
        store,
        credentialsState,
        { credentials.takeIf { signedIn } },
        { recipes[it] ?: RecipeId.Waiting },
        object : Clock() {
            override fun getZone(): ZoneId = berlin

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = now
        },
    )

    @After
    fun stopServer() {
        web.close()
    }

    /** Runs a meal sync and returns only the requests it sent. */
    protected suspend fun sync(): Pair<SyncResult, List<String>> {
        val before = server.log.size
        val result = engine.run()
        return result to server.log.drop(before)
    }

    /** A calendar for events on the server, chosen as the plan in Kombu; returns its server path and the plan. */
    protected fun plan(
        name: String = "Essensplan",
        writable: Boolean = true,
        description: String? = null,
    ): Pair<String, PlanCalendar> {
        val path = server.addCollection(
            name,
            components = setOf("VEVENT"),
            writable = writable,
            description = description,
        )
        val plan = store.choose(
            PlanCalendar(
                href = web.url(path).toString(),
                name = name,
                color = null,
                description = description,
                writable = writable,
                owned = true,
            ),
        )
        return path to plan
    }

    protected fun at(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(berlin)

    /** A meal as Kombu plans it: [minutes] long from [start] (Berlin time). */
    protected fun event(uid: String, summary: String, start: String, minutes: Long = 30): VEvent =
        VEvent.create(uid, summary, at(start), at(start).plusMinutes(minutes), clock)

    protected fun ics(uid: String, summary: String, start: String): String = event(uid, summary, start).toIcs()

    protected fun href(path: String, uid: String): String = web.url("$path$uid.ics").toString()

    /** The server's current event [uid] in [path]. */
    protected fun onServer(path: String, uid: String): VEvent? =
        server.stored.getValue(path).objects["$uid.ics"]?.let { VEvent.parse(it.ics) }

    protected fun etagOnServer(path: String, uid: String): String =
        server.stored.getValue(path).objects.getValue("$uid.ics").etag

    /** Changes the server's event [uid] as another member would; returns the new ETag. */
    protected fun elsewhere(path: String, uid: String, change: VEvent.() -> Unit): String {
        val event = checkNotNull(onServer(path, uid)).apply(change)
        return server.putObject(path, "$uid.ics", event.toIcs())
    }

    /** A meal planned here and not uploaded yet. */
    protected fun created(
        plan: PlanCalendar,
        path: String,
        uid: String,
        summary: String,
        start: String,
        recipe: Long? = null,
    ): LocalMeal = store.add(
        LocalMeal(
            calendarId = plan.localId,
            href = href(path, uid),
            local = ics(uid, summary, start),
            state = TaskState.CREATED,
            localChangeAt = 1,
            pendingRecipeLocalId = recipe,
        ),
    )

    /** Edits the meal's shown version as the user would. */
    protected fun edit(meal: LocalMeal, change: VEvent.() -> Unit) {
        val event = checkNotNull(VEvent.parse(checkNotNull(meal.shown), clock)).apply(change)
        val state = if (meal.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
        store.edit(meal, meal.copy(local = event.toIcs(), state = state, localChangeAt = 1))
    }

    /** Removes the meal as the user would. */
    protected fun remove(meal: LocalMeal) {
        store.edit(meal, meal.copy(state = TaskState.DELETED, localChangeAt = 1))
    }

    protected fun startOf(meal: LocalMeal?): Instant? = meal?.shown?.let { VEvent.parse(it)?.times(berlin)?.start }

    protected companion object {
        fun isPut(request: RecordedRequest): Boolean = request.method == "PUT"

        const val REPORT = "REPORT"
    }
}
