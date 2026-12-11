package io.github.tycho991.kombu.data.sharing

import io.github.tycho991.kombu.caldavclient.DescriptionResult
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.caldavclient.ShareResult
import io.github.tycho991.kombu.caldavclient.Sharee
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.meals.ChooseResult
import io.github.tycho991.kombu.data.meals.PlanCalendarRepository
import io.github.tycho991.kombu.data.meals.PlanCalendarsApi
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.data.tasks.TaskListRepository
import io.github.tycho991.kombu.data.tasks.TaskListsApi
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Task 3.1 of list-sharing: the sharing repository shares through the client and sets the stored `sharedByMe` only
 * after a successful share, and records rejected credentials (spec sharing, "Shares from Kombu allow editing" and
 * "Sharing needs network", design D5).
 */
@RunWith(RobolectricTestRunner::class)
class SharingRepositoryTest {
    private val database = inMemoryDatabase()
    private val kim = Sharee("principals/users/kim", "Kim", group = false)

    /** Answers every share with [answer] and remembers what was asked. */
    private class FakeSharingApi(var answer: NextcloudResult<ShareResult>) : SharingApi {
        val shared = mutableListOf<Triple<HttpUrl, Boolean, Sharee>>()

        override suspend fun shares(collection: HttpUrl): NextcloudResult<List<Share>> =
            NextcloudResult.Success(emptyList())

        override suspend fun search(text: String): NextcloudResult<List<Sharee>> =
            NextcloudResult.Failure(NextcloudError.Unreachable)

        override suspend fun share(collection: HttpUrl, owned: Boolean, sharee: Sharee): NextcloudResult<ShareResult> {
            shared += Triple(collection, owned, sharee)
            return answer
        }
    }

    private val api = FakeSharingApi(NextcloudResult.Success(ShareResult.Shared))

    /** Remembers whether the credentials were rejected. */
    private val credentials = object : CredentialsState {
        var rejected = false

        override suspend fun credentialsRejected(): Boolean = rejected

        override suspend fun rejectCredentials() {
            rejected = true
        }
    }
    private val sharing = SharingRepository(database, api, credentials)

    private val lists = TaskListRepository(
        database,
        object : TaskListsApi {
            override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
                NextcloudResult.Failure(NextcloudError.Unreachable)

            override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
                NextcloudResult.Failure(NextcloudError.Unreachable)
        },
    )

    @After
    fun close() {
        database.close()
    }

    private fun href(name: String) = "https://cloud.example.org/remote.php/dav/calendars/alex/$name/"

    private suspend fun chosenList(name: String, owned: Boolean = true) = lists.choose(
        TaskList(href(name).toHttpUrl(), name, null, "c1", null, writable = true, owned = owned),
    )

    private suspend fun stored(name: String) = lists.lists().first().single { it.name == name }

    @Test
    fun aSuccessfulShareMarksTheStoredListAsShared() = runTest {
        chosenList("Einkauf")

        val result = sharing.share(href("Einkauf"), ShareKind.SHOPPING_LIST, kim)

        assertEquals(NextcloudResult.Success(ShareResult.Shared), result)
        assertEquals(listOf(Triple(href("Einkauf").toHttpUrl(), true, kim)), api.shared)
        assertTrue(stored("Einkauf").sharedByMe)
    }

    @Test
    fun aRefusedShareChangesNothing() = runTest {
        chosenList("Einkauf")
        api.answer = NextcloudResult.Failure(NextcloudError.ServerError(403))

        val result = sharing.share(href("Einkauf"), ShareKind.SHOPPING_LIST, kim)

        assertEquals(NextcloudResult.Failure(NextcloudError.ServerError(403)), result)
        assertFalse(stored("Einkauf").sharedByMe)
    }

    @Test
    fun offlineNothingChanges() = runTest {
        chosenList("Einkauf")
        api.answer = NextcloudResult.Failure(NextcloudError.Unreachable)

        assertEquals(
            NextcloudResult.Failure(NextcloudError.Unreachable),
            sharing.share(href("Einkauf"), ShareKind.SHOPPING_LIST, kim),
        )
        assertFalse(stored("Einkauf").sharedByMe)
    }

    @Test
    fun rejectedCredentialsAreRecordedSoTheAppOffersToSignInAgain() = runTest {
        chosenList("Einkauf")
        api.answer = NextcloudResult.Failure(NextcloudError.Unauthorized)

        sharing.share(href("Einkauf"), ShareKind.SHOPPING_LIST, kim)

        assertTrue(credentials.credentialsRejected())
        assertFalse(stored("Einkauf").sharedByMe)
    }

    @Test
    fun otherFailuresLeaveTheCredentialsAlone() = runTest {
        sharing.search("Ki")

        assertFalse(credentials.credentialsRejected())
    }

    @Test
    fun aStoredListOfAnotherAccountIsPassedOnAsNotOwned() = runTest {
        chosenList("Haushalt", owned = false)
        api.answer = NextcloudResult.Success(ShareResult.NotOwner)

        sharing.share(href("Haushalt"), ShareKind.SHOPPING_LIST, kim)

        assertFalse(api.shared.single().second)
        assertFalse(stored("Haushalt").sharedByMe)
    }

    @Test
    fun aListThatIsNotStoredIsSharedAsTheServerReportedIt() = runTest {
        val result = sharing.share(href("Drogerie"), ShareKind.SHOPPING_LIST, kim)

        assertEquals(NextcloudResult.Success(ShareResult.Shared), result)
        assertTrue(api.shared.single().second)
        assertTrue(lists.lists().first().isEmpty())
    }

    @Test
    fun aSuccessfulShareMarksThePlanCalendarAsShared() = runTest {
        val plans = PlanCalendarRepository(
            database,
            object : PlanCalendarsApi {
                override suspend fun calendars(): NextcloudResult<List<EventCalendar>> =
                    NextcloudResult.Failure(NextcloudError.Unreachable)

                override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> =
                    NextcloudResult.Failure(NextcloudError.Unreachable)

                override suspend fun setDescription(calendar: EventCalendar, text: String) =
                    NextcloudResult.Success(DescriptionResult.Written)
            },
        )
        val calendar = EventCalendar(href("plan").toHttpUrl(), "Essensplan", null, null, "c1", true, owned = true)
        plans.choose(calendar) as ChooseResult.Chosen

        sharing.share(href("plan"), ShareKind.PLAN_CALENDAR, kim)

        assertTrue(checkNotNull(plans.calendar().first()).sharedByMe)
    }
}
