package io.github.tycho991.kombu.sync.tasks

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.CalDavTaskListsApi
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.RoomTaskStore
import io.github.tycho991.kombu.data.tasks.TaskEdit
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 5.1 of task-sync: the task sync on Android's runtime, with ical4j, dav4jvm on Android's own XML pull parser,
 * Ktor on OkHttp and Room, against a fake CalDAV server on the device. Run it on an emulator; CI does not.
 */
@RunWith(AndroidJUnit4::class)
class TaskSyncOnDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, KombuDatabase::class.java).build()
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private lateinit var credentials: NextcloudCredentials

    private val noRejection = object : CredentialsState {
        override suspend fun credentialsRejected(): Boolean = false

        override suspend fun rejectCredentials() = Unit
    }

    /** A task as another app writes it: a time zone, a reminder and a field Kombu does not know. */
    private val fromElsewhere = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Example//Tasks//EN
        BEGIN:VTIMEZONE
        TZID:Europe/Berlin
        BEGIN:STANDARD
        DTSTART:19701025T030000
        TZOFFSETFROM:+0200
        TZOFFSETTO:+0100
        RRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=10
        END:STANDARD
        END:VTIMEZONE
        BEGIN:VTODO
        UID:milch
        DTSTAMP:20261130T080000Z
        SUMMARY:Milch
        DUE;TZID=Europe/Berlin:20261201T180000
        X-OTHER-APP:value
        BEGIN:VALARM
        ACTION:DISPLAY
        TRIGGER:-PT15M
        END:VALARM
        END:VTODO
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n") + "\r\n"

    @Before
    fun start() {
        web.dispatcher = server
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
    }

    @After
    fun stop() {
        web.close()
        database.close()
    }

    @Test
    fun choosesAListSyncsMergesAndDeletesOnTheDevice() = runBlocking {
        val path = server.addCollection("Einkauf")
        server.addCollection("Termine", components = setOf(FakeCalDavServer.VEVENT))
        server.putObject(path, "milch.ics", fromElsewhere)
        val lists = TaskListRepository(database, CalDavTaskListsApi(client) { credentials })
        val tasks = TaskRepository(database)
        val engine = TaskSyncEngine(client, RoomTaskStore(database), noRejection, { credentials })

        val available = (lists.availableLists() as NextcloudResult.Success).value
        val list = lists.choose(available.single().list)
        assertEquals(SyncResult.Success, engine.run())
        val milch = tasks.tasks(list.localId).first().single()

        assertTrue(tasks.change(milch.localId, TaskEdit.Complete) is EditResult.Done)
        val brot = tasks.create(list.localId, "Brot", listOf("Bäcker")) as EditResult.Done
        val renamed = checkNotNull(VTodo.parse(server.stored.getValue(path).objects.getValue("milch.ics").ics))
        renamed.summary = "Hafermilch"
        server.putObject(path, "milch.ics", renamed.toIcs())
        assertEquals(SyncResult.Success, engine.run())

        val written = server.stored.getValue(path).objects.getValue("milch.ics").ics
        val merged = checkNotNull(VTodo.parse(written))
        assertEquals("Hafermilch" to TaskStatus.COMPLETED, merged.summary to merged.status)
        assertTrue(written.contains("X-OTHER-APP:value"))
        assertTrue(written.contains("TRIGGER:-PT15M"))
        assertTrue(written.contains("DUE;TZID=Europe/Berlin:20261201T180000"))
        val onServer = server.stored.getValue(path).objects.values.mapNotNull { VTodo.parse(it.ics) }
        assertEquals(listOf("Bäcker"), onServer.single { it.summary == "Brot" }.categories)
        assertTrue(tasks.tasks(list.localId).first().all { it.state == TaskState.SYNCED })

        tasks.delete(brot.localId)
        assertEquals(SyncResult.Success, engine.run())
        assertNull(server.stored.getValue(path).objects.values.firstOrNull { VTodo.parse(it.ics)?.summary == "Brot" })
        val left = tasks.tasks(list.localId).first().map { it.shown?.let(VTodo::parse)?.summary }
        assertEquals(listOf("Hafermilch"), left)
    }
}
