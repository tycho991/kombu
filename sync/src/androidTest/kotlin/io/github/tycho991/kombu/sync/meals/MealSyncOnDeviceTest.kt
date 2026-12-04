package io.github.tycho991.kombu.sync.meals

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.CalDavPlanCalendarsApi
import io.github.tycho991.kombu.data.meals.ChooseResult
import io.github.tycho991.kombu.data.meals.MealEdit
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.meals.MealResult
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.RecipeId
import io.github.tycho991.kombu.data.meals.RoomMealStore
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.CredentialsState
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Task 3.4 of meal-plan: the meal sync on Android's runtime, with ical4j's time zones and recurrence, dav4jvm on
 * Android's own XML pull parser, Ktor on OkHttp and Room, against a fake CalDAV server on the device. Run it on an
 * emulator or a phone; CI does not.
 */
@RunWith(AndroidJUnit4::class)
class MealSyncOnDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, KombuDatabase::class.java).build()
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private val berlin = ZoneId.of("Europe/Berlin")
    private val clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), berlin)
    private lateinit var credentials: NextcloudCredentials

    private val noRejection = object : CredentialsState {
        override suspend fun credentialsRejected(): Boolean = false

        override suspend fun rejectCredentials() = Unit
    }

    /** A weekly dinner as another app writes it: a time zone, a reminder and a field Kombu does not know. */
    private val weekly = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Example//Calendar//EN
        BEGIN:VTIMEZONE
        TZID:Europe/Berlin
        BEGIN:STANDARD
        DTSTART:19701025T030000
        TZOFFSETFROM:+0200
        TZOFFSETTO:+0100
        RRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=10
        END:STANDARD
        BEGIN:DAYLIGHT
        DTSTART:19700329T020000
        TZOFFSETFROM:+0100
        TZOFFSETTO:+0200
        RRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=3
        END:DAYLIGHT
        END:VTIMEZONE
        BEGIN:VEVENT
        UID:pizza
        DTSTAMP:20261101T080000Z
        SUMMARY:Pizza
        DTSTART;TZID=Europe/Berlin:20261106T190000
        DTEND;TZID=Europe/Berlin:20261106T200000
        RRULE:FREQ=WEEKLY;BYDAY=FR
        X-OTHER-APP:value
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n") + "\r\n"

    /** A dinner another member planned, with a reminder. */
    private val dal = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Example//Calendar//EN
        BEGIN:VEVENT
        UID:dal
        DTSTAMP:20261101T080000Z
        SUMMARY:Dal
        DTSTART:20261203T173000Z
        DTEND:20261203T180000Z
        BEGIN:VALARM
        ACTION:DISPLAY
        TRIGGER:-PT30M
        END:VALARM
        END:VEVENT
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
    fun choosesAPlanSyncsExpandsAndMovesOnTheDevice() = runBlocking {
        val path = server.addCollection("Essensplan", components = setOf(FakeCalDavServer.VEVENT))
        server.putObject(path, "pizza.ics", weekly)
        server.putObject(path, "dal.ics", dal)
        val calendars = PlanCalendarRepository(database, CalDavPlanCalendarsApi(client) { credentials })
        val meals = MealRepository(database, { "$it Portionen" }, { credentials.server.url }, clock, { berlin })
        val engine = MealSyncEngine(
            client,
            RoomMealStore(database) { berlin },
            noRejection,
            { credentials },
            { RecipeId.Gone },
            clock,
        )

        val available = (calendars.availableCalendars() as NextcloudResult.Success).value
        assertTrue(calendars.choose(available.single().calendar) is ChooseResult.Chosen)
        assertEquals(SyncResult.Success, engine.run())

        // The weekly pizza is expanded into this week's Friday, in Berlin time, in the dinner slot.
        val week = meals.week(LocalDate.of(2026, 11, 30)).first()
        val pizza = week.single { it.title == "Pizza" }
        assertEquals(LocalDate.of(2026, 12, 4) to MealSlot.DINNER, pizza.date to pizza.slot)
        assertTrue(pizza.recurring)
        val dinner = week.single { it.title == "Dal" }
        assertEquals(LocalDate.of(2026, 12, 3) to MealSlot.DINNER, dinner.date to dinner.slot)

        // Planning and moving write events with a VTIMEZONE, and the reminder of the moved one survives.
        val planned = meals.add(LocalDate.of(2026, 12, 5), MealSlot.LUNCH, "Linsensuppe", servings = 4)
        assertTrue(planned is MealResult.Done)
        assertTrue(meals.change(dinner.localId, MealEdit.Move(LocalDate.of(2026, 12, 6), MealSlot.LUNCH)) is MealResult.Done)
        assertEquals(SyncResult.Success, engine.run())

        val objects = server.stored.getValue(path).objects
        val suppe = objects.values.single { VEvent.parse(it.ics)?.summary == "Linsensuppe" }.ics
        assertTrue(suppe.contains("BEGIN:VTIMEZONE"))
        assertTrue(suppe.contains("DTSTART;TZID=Europe/Berlin:20261205T123000"))
        assertEquals(4, VEvent.parse(suppe)?.servings)
        val moved = objects.getValue("dal.ics").ics
        assertTrue(moved.contains("TRIGGER:-PT30M"))
        val start = checkNotNull(VEvent.parse(moved)?.times(berlin)?.start)
        assertEquals(LocalTime.of(12, 30), start.atZone(berlin).toLocalTime())
        assertEquals(LocalDate.of(2026, 12, 6), start.atZone(berlin).toLocalDate())
        assertTrue(objects.getValue("pizza.ics").ics.contains("X-OTHER-APP:value"))
        assertTrue(meals.week(LocalDate.of(2026, 11, 30)).first().all { it.state == TaskState.SYNCED })
    }
}
