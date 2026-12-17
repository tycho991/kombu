package io.github.tycho991.kombu.caldavclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tasks 2.2 and 2.3 of shared-list-names: the owner and sharing of task lists and calendars, and their names without
 * the owner that Nextcloud appends (specs caldav-tasks and caldav-events, design D1 to D3).
 */
class SharingTest {
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private lateinit var credentials: NextcloudCredentials

    @BeforeEach
    fun start() {
        web.dispatcher = server
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private fun <T> NextcloudResult<T>.value(): T = (this as NextcloudResult.Success).value

    private suspend fun lists(): Map<String?, TaskList> = client.taskLists(credentials).value().associateBy { it.name }

    private suspend fun calendars(): Map<String?, EventCalendar> =
        client.calendars(credentials).value().associateBy { it.name }

    private fun shareList(name: String, ownerName: String? = "Sam", components: Set<String> = setOf(VTODO)) =
        server.addCollection(name, components = components, owner = SAM, ownerName = ownerName)

    // caldav-tasks, "Owner and sharing of task lists"

    @Test
    fun `a list another account shares is not owned and names its owner`() = runTest {
        shareList("Einkauf")

        val list = lists().getValue("Einkauf")

        assertFalse(list.owned)
        assertEquals("Sam", list.ownerName)
        assertFalse(list.sharedByMe)
    }

    @Test
    fun `an own list shared with a group is owned and shared`() = runTest {
        server.addCollection("Haushalt", shares = listOf(FakeCalDavServer.Share("principals/groups/family")))

        val list = lists().getValue("Haushalt")

        assertTrue(list.owned)
        assertNull(list.ownerName)
        assertTrue(list.sharedByMe)
    }

    @Test
    fun `an own list shared with nobody is owned and not shared`() = runTest {
        server.addCollection("Drogerie")

        val list = lists().getValue("Drogerie")

        assertTrue(list.owned)
        assertNull(list.ownerName)
        assertFalse(list.sharedByMe)
    }

    @Test
    fun `a list without an owner on the server counts as owned`() = runTest {
        server.addCollection("Vorrat", owner = null)

        assertTrue(lists().getValue("Vorrat").owned)
    }

    @Test
    fun `a new list is owned and not shared`() = runTest {
        val list = client.createTaskList(credentials, "Baumarkt").value()

        assertEquals("Baumarkt", list.name)
        assertTrue(list.owned)
        assertFalse(list.sharedByMe)
    }

    // caldav-tasks, "Names of shared task lists"

    @Test
    fun `the owner's suffix is removed from a shared list`() = runTest {
        shareList("Einkauf")

        assertEquals(setOf("Einkauf"), lists().keys)
    }

    @Test
    fun `other parentheses stay in the name of a shared list`() = runTest {
        shareList("Party (Samstag)")

        assertEquals(setOf("Party (Samstag)"), lists().keys)
    }

    @Test
    fun `without an owner name the shared list keeps the name the server sends`() = runTest {
        server.nextcloud = false
        shareList("Einkauf (Sam)")

        val list = lists().getValue("Einkauf (Sam)")

        assertFalse(list.owned)
        assertNull(list.ownerName)
    }

    @Test
    fun `an own list keeps its parentheses, also when they hold the account's name`() = runTest {
        server.addCollection("Getränke (Keller)")
        server.addCollection("Notizen (Alex)")

        assertEquals(setOf("Getränke (Keller)", "Notizen (Alex)"), lists().keys)
    }

    @Test
    fun `a shared list whose whole name is the owner's suffix keeps it`() = runTest {
        val path = shareList("Einkauf")
        server.stored.getValue(path).name = ""

        assertTrue(lists().keys.single().orEmpty().contains("(Sam)"))
    }

    // caldav-events, "Owner and sharing of calendars" and "Names of shared calendars"

    @Test
    fun `a calendar another account shares names its owner and loses the suffix`() = runTest {
        shareList("Essensplan", components = setOf(VEVENT))

        val calendar = calendars().getValue("Essensplan")

        assertFalse(calendar.owned)
        assertEquals("Sam", calendar.ownerName)
        assertFalse(calendar.sharedByMe)
    }

    @Test
    fun `an own calendar shared with another account is owned and shared`() = runTest {
        server.addCollection(
            "Essensplan",
            components = setOf(VEVENT),
            shares = listOf(FakeCalDavServer.Share("principals/users/sam")),
        )

        val calendar = calendars().getValue("Essensplan")

        assertTrue(calendar.owned)
        assertNull(calendar.ownerName)
        assertTrue(calendar.sharedByMe)
    }

    @Test
    fun `other parentheses stay in the name of a shared calendar`() = runTest {
        shareList("Grillen (Samstag)", components = setOf(VEVENT))

        assertEquals(setOf("Grillen (Samstag)"), calendars().keys)
    }

    @Test
    fun `a calendar without an owner on the server is not owned`() = runTest {
        server.addCollection("Termine", components = setOf(VEVENT), owner = null)

        assertFalse(calendars().getValue("Termine").owned)
    }

    private companion object {
        const val SAM = "/remote.php/dav/principals/users/sam/"
        const val VTODO = FakeCalDavServer.VTODO
        const val VEVENT = FakeCalDavServer.VEVENT
    }
}
