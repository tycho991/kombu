package io.github.tycho991.kombu.caldavclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.testcaldavserver.FakeCalDavServer
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tasks 2.2 to 2.4 of list-sharing: reading the shares of a collection, searching users and groups, and sharing for
 * editing (spec caldav-sharing, design D1 and D2).
 */
class ShareTest {
    private val server = FakeCalDavServer()
    private val web = MockWebServer()
    private val client = CalDavClient(OkHttpClient())
    private lateinit var credentials: NextcloudCredentials

    @BeforeEach
    fun start() {
        web.dispatcher = server
        web.start()
        credentials = NextcloudCredentials(ServerAddress.of(web.url("/")), "alex", "app-password")
        server.directory += listOf(
            FakeCalDavServer.Principal("principals/users/kim", "Kim"),
            FakeCalDavServer.Principal("principals/users/alexandra", "Alexandra"),
            FakeCalDavServer.Principal("principals/users/sandra", "Sandra Alessi"),
            FakeCalDavServer.Principal("principals/groups/familie", "Familie"),
            FakeCalDavServer.Principal("principals/groups/alex-fans", "Alex fans"),
            FakeCalDavServer.Principal("principals/calendar-rooms/kitchen", "Alex's kitchen"),
        )
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private fun <T> NextcloudResult<T>.value(): T = (this as NextcloudResult.Success).value

    private fun url(path: String) = web.url(path)

    private val kim = Sharee("principals/users/kim", "Kim", group = false)
    private val familie = Sharee("principals/groups/familie", "Familie", group = true)

    // "Read the shares of a collection"

    @Test
    fun `two shares are reported with their kind and access`() = runTest {
        val path = server.addCollection(
            "Einkauf",
            shares = listOf(
                FakeCalDavServer.Share("principals/users/kim", readWrite = true),
                FakeCalDavServer.Share("principals/groups/familie", readWrite = false),
            ),
        )

        val shares = client.shares(credentials, url(path)).value()

        assertEquals(listOf(Share(kim, writable = true), Share(familie, writable = false)), shares)
    }

    @Test
    fun `a list shared with nobody has no shares and no error`() = runTest {
        val path = server.addCollection("Drogerie")

        assertEquals(NextcloudResult.Success(emptyList<Share>()), client.shares(credentials, url(path)))
    }

    @Test
    fun `a share without a display name is reported without one`() = runTest {
        val path = server.addCollection("Einkauf", shares = listOf(FakeCalDavServer.Share("principals/users/unknown")))

        val share = client.shares(credentials, url(path)).value().single()

        assertEquals(Sharee("principals/users/unknown", null, group = false), share.sharee)
    }

    // "Search users and groups"

    @Test
    fun `matching users and a group are found by display or login name`() = runTest {
        val found = client.searchSharees(credentials, "ale").value()

        assertEquals(
            listOf(
                Sharee("principals/users/alexandra", "Alexandra", group = false),
                Sharee("principals/users/sandra", "Sandra Alessi", group = false),
                Sharee("principals/groups/alex-fans", "Alex fans", group = true),
            ),
            found,
        )
        assertTrue(server.log.contains("REPORT ${FakeCalDavServer.PRINCIPALS}"))
    }

    @Test
    fun `the account itself and rooms are not reported`() = runTest {
        val found = client.searchSharees(credentials, "alex").value().map { it.principal }

        assertEquals(listOf("principals/users/alexandra", "principals/groups/alex-fans"), found)
    }

    @Test
    fun `a text nobody matches finds nobody without an error`() = runTest {
        assertEquals(NextcloudResult.Success(emptyList<Sharee>()), client.searchSharees(credentials, "zzz"))
    }

    @Test
    fun `a blank text finds nobody and sends nothing`() = runTest {
        assertEquals(NextcloudResult.Success(emptyList<Sharee>()), client.searchSharees(credentials, "  "))
        assertTrue(server.log.isEmpty())
    }

    @Test
    fun `the search text is escaped`() = runTest {
        server.directory += FakeCalDavServer.Principal("principals/users/bea", "B&A <Team>")

        val found = client.searchSharees(credentials, "B&A <").value()

        assertEquals(listOf("B&A <Team>"), found.map { it.name })
    }

    // "Add a share for editing"

    @Test
    fun `sharing a list allows editing and is read back`() = runTest {
        val path = server.addCollection("Einkauf")

        val result = client.share(credentials, url(path), owned = true, kim)

        assertEquals(NextcloudResult.Success(ShareResult.Shared), result)
        assertEquals(
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<o:share xmlns:d="DAV:" xmlns:o="http://owncloud.org/ns"><o:set>""" +
                """<d:href>principal:principals/users/kim</d:href><o:read-write/></o:set></o:share>""",
            server.posts.single(),
        )
        assertEquals(listOf(Share(kim, writable = true)), client.shares(credentials, url(path)).value())
    }

    @Test
    fun `existing shares stay as they are`() = runTest {
        val path = server.addCollection(
            "Einkauf",
            shares = listOf(FakeCalDavServer.Share("principals/groups/familie", readWrite = false)),
        )

        client.share(credentials, url(path), owned = true, kim)

        assertEquals(
            listOf(Share(familie, writable = false), Share(kim, writable = true)),
            client.shares(credentials, url(path)).value(),
        )
        assertFalse(server.posts.single().contains("remove"))
    }

    @Test
    fun `sharing a calendar works the same way`() = runTest {
        val path = server.addCollection("Essensplan", components = setOf(FakeCalDavServer.VEVENT))

        assertEquals(NextcloudResult.Success(ShareResult.Shared), client.share(credentials, url(path), true, familie))
        assertEquals(listOf(Share(familie, writable = true)), client.shares(credentials, url(path)).value())
    }

    @Test
    fun `a user or group whose id needs escaping is found and shared under the principal Nextcloud stores`() = runTest {
        server.directory += listOf(
            FakeCalDavServer.Principal("principals/users/kim x", "Kim X"),
            FakeCalDavServer.Principal("principals/groups/Family+Members", "Family Members"),
        )
        val path = server.addCollection("Einkauf")

        val found = client.searchSharees(credentials, "kim x").value() +
            client.searchSharees(credentials, "members").value()
        found.forEach { client.share(credentials, url(path), owned = true, it) }

        assertEquals(
            listOf(
                Sharee("principals/users/kim x", "Kim X", group = false),
                Sharee("principals/groups/Family+Members", "Family Members", group = true),
            ),
            found,
        )
        assertEquals(found, client.shares(credentials, url(path)).value().map { it.sharee })
    }

    @Test
    fun `a user or group the server reports twice is listed once`() = runTest {
        server.directory += FakeCalDavServer.Principal("principals/users/kim", "Kim")
        val path = server.addCollection(
            "Einkauf",
            shares = listOf(
                FakeCalDavServer.Share("principals/users/kim"),
                FakeCalDavServer.Share("principals/users/kim", readWrite = false),
            ),
        )

        assertEquals(listOf(kim), client.searchSharees(credentials, "kim").value())
        assertEquals(listOf(Share(kim, writable = true)), client.shares(credentials, url(path)).value())
    }

    // "Sharing failures are reported, not thrown"

    @Test
    fun `a list another account owns is not shared and nothing is sent`() = runTest {
        val path = server.addCollection("Haushalt", owner = "/remote.php/dav/principals/users/sam/", ownerName = "Sam")

        val result = client.share(credentials, url(path), owned = false, kim)

        assertEquals(NextcloudResult.Success(ShareResult.NotOwner), result)
        assertTrue(server.log.isEmpty())
    }

    @Test
    fun `without network every sharing call reports offline`() = runTest {
        val path = server.addCollection("Einkauf")
        server.drop()

        val offline = NextcloudResult.Failure(NextcloudError.Unreachable)
        assertEquals(offline, client.share(credentials, url(path), owned = true, kim))
        assertEquals(offline, client.shares(credentials, url(path)))
        assertEquals(offline, client.searchSharees(credentials, "kim"))
        server.heal()
        assertTrue(server.stored.getValue(path).shares.isEmpty())
    }

    @Test
    fun `rejected credentials and refused shares are reported and change nothing`() = runTest {
        val path = server.addCollection("Einkauf")
        server.fail(401)
        val rejected = client.share(credentials, url(path), owned = true, kim)
        assertEquals(NextcloudResult.Failure(NextcloudError.Unauthorized), rejected)
        server.heal()
        server.fail(403) { it.method == "POST" }

        assertEquals(
            NextcloudResult.Failure(NextcloudError.ServerError(403)),
            client.share(credentials, url(path), owned = true, kim),
        )
        assertTrue(server.stored.getValue(path).shares.isEmpty())
    }
}
