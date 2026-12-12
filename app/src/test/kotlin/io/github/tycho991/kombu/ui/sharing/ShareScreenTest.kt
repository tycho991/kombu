package io.github.tycho991.kombu.ui.sharing

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.caldavclient.Share
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.ui.shopping.ShoppingTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Tasks 4.2 to 4.4 of list-sharing on "Manage lists": the share button on own lists, the share screen in its states,
 * and the offer to share a new list (spec sharing, design D3 to D5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ShareScreenTest : ShoppingTestBase() {
    private val einkauf = "https://cloud.example.org/remote.php/dav/calendars/alex/einkauf/"

    /** Opens the share screen of the own list "Einkauf" from "Manage lists". */
    private fun openShareScreen() {
        openManageLists()
        waitFor("Einkauf")
        composeRule.onNodeWithContentDescription("Share Einkauf").performClick()
        waitFor("Share “Einkauf”")
    }

    /** Types [text] into the search and lets the pause before the search pass. */
    private fun search(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ShareViewModel.SEARCH_DELAY_MILLIS))
    }

    private fun people() {
        app.sharingApi.person("alex", "Alex")
        app.sharingApi.person("alexandra", "Alexandra")
        app.sharingApi.person("alex-fans", "Alex fans", group = true)
        app.sharingApi.person("kim", "Kim")
    }

    // "Sharing a list from Kombu"

    @Test
    fun ownListsOfferSharingAndListsOfOtherAccountsOrReadOnlyListsDoNot() {
        start {
            lists.add("einkauf", "Einkauf")
            lists.add("haushalt_shared_by_sam", "Haushalt", owned = false, ownerName = "Sam")
            lists.add("vorrat", "Vorrat", writable = false)
        }

        openManageLists()
        waitFor("Haushalt")
        waitFor("Vorrat")

        composeRule.onAllNodesWithContentDescription("Share Haushalt").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Share Vorrat").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Share Einkauf").performClick()
        waitFor("Share “Einkauf”")
    }

    // "Finding people to share with"

    @Test
    fun searchingShowsUsersAndGroupsButNotThoseAlreadyShared() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
            sharingApi.shares[einkauf] = mutableListOf(Share(sharingApi.directory[0], writable = true))
        }
        openShareScreen()

        search("ale")

        waitFor("Alexandra")
        composeRule.onNodeWithContentDescription("Share with Alex fans").assertIsDisplayed()
        composeRule.onAllNodesWithText("Group").assertCountEquals(1)
        // Alex is listed once, among the shares, and not offered again.
        composeRule.onAllNodesWithText("Alex").assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Share with Alex").assertCountEquals(0)
        composeRule.onAllNodesWithText("Kim").assertCountEquals(0)
    }

    @Test
    fun theSearchStartsAfterTwoCharactersAndAPause() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
        }
        openShareScreen()

        search("a")
        assertTrue(app.sharingApi.searches.isEmpty())
        search("l")
        waitFor("Alexandra")

        assertEquals(listOf("al"), app.sharingApi.searches)
    }

    @Test
    fun aSearchWithoutMatchesSaysSo() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
        }
        openShareScreen()

        search("zz")

        waitFor("Nobody found.")
    }

    @Test
    fun aMatchThatAlreadyHasAccessIsListedAmongTheSharesAndIsNotNobody() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
            sharingApi.shares[einkauf] = mutableListOf(Share(sharingApi.directory[3], writable = true))
        }
        openShareScreen()

        search("kim")

        composeRule.waitForIdle()
        assertEquals(listOf("kim"), app.sharingApi.searches)
        assertEquals(0, count(hasText("Nobody found.")))
        composeRule.onAllNodesWithText("Kim").assertCountEquals(1)
    }

    @Test
    fun aChangedSearchDropsTheOldAnswerAtOnce() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
        }
        openShareScreen()
        search("alexa")
        waitFor("Alexandra")

        composeRule.onNode(hasSetTextAction()).performTextInput("x")

        composeRule.onAllNodesWithText("Alexandra").assertCountEquals(0)
        assertEquals(listOf("alexa"), app.sharingApi.searches)
    }

    // "Shares from Kombu allow editing"

    @Test
    fun sharingWithAUserListsThemAndMarksTheList() {
        start {
            runBlocking { taskLists.choose(lists.add("einkauf", "Einkauf")) }
            people()
        }
        openShareScreen()
        waitFor("Not shared with anyone yet.")
        search("alexa")
        waitFor("Alexandra")

        composeRule.onNodeWithContentDescription("Share with Alexandra").performClick()

        waitUntil("Alexandra shared") { app.sharingApi.shares[einkauf].orEmpty().isNotEmpty() }
        waitUntilGone("Not shared with anyone yet.")
        assertEquals(listOf("Alexandra" to true), app.sharingApi.shares[einkauf]?.map { it.sharee.name to it.writable })
        composeRule.onAllNodesWithContentDescription("Share with Alexandra").assertCountEquals(0)
        composeRule.onNodeWithText("Alexandra").assertIsDisplayed()
        assertTrue(runBlocking { app.taskLists.lists().first() }.single().sharedByMe)
        goBack()
        waitFor("Manage lists")
        waitUntil("the share symbol on Einkauf") {
            count(hasContentDescription("Shared by you")) > 0
        }
    }

    // "Who a list is shared with"

    @Test
    fun sharesMadeElsewhereAreListedWithReadOnlyMarksAndTheNextcloudHint() {
        start {
            lists.add("einkauf", "Einkauf")
            people()
            sharingApi.shares[einkauf] = mutableListOf(
                Share(sharingApi.directory[0], writable = true),
                Share(sharingApi.directory[3], writable = false),
            )
        }

        openShareScreen()

        waitFor("Kim")
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onAllNodesWithText("Read only").assertCountEquals(1)
        composeRule.onNodeWithText("Shares are changed or removed in Nextcloud.").assertExists()
    }

    // "Sharing needs network"

    @Test
    fun offlineTheScreenSaysSoAndOffersNoSearch() {
        start { lists.add("einkauf", "Einkauf") }
        openManageLists()
        waitFor("Einkauf")
        app.sharingApi.online = false

        composeRule.onNodeWithContentDescription("Share Einkauf").performClick()

        waitFor("Sharing needs a connection to your Nextcloud.")
        assertEquals(0, count(hasSetTextAction()))
        app.sharingApi.online = true
        composeRule.onNodeWithText("Try again").performClick()
        waitFor("Not shared with anyone yet.")
    }

    @Test
    fun rejectedCredentialsAskToSignInAgain() {
        start {
            lists.add("einkauf", "Einkauf")
            sharingApi.sharesError = NextcloudError.Unauthorized
        }
        openManageLists()
        waitFor("Einkauf")

        composeRule.onNodeWithContentDescription("Share Einkauf").performClick()

        waitFor("Sign in again to keep syncing", substring = true)
        assertEquals(0, count(hasSetTextAction()))
        assertTrue(runBlocking { app.recipes.credentialsRejected() })
    }

    @Test
    fun sharesTheServerCannotTellAreNotBlamedOnTheConnection() {
        start {
            lists.add("einkauf", "Einkauf")
            sharingApi.sharesError = NextcloudError.ServerError(SERVER_ERROR)
        }
        openManageLists()
        waitFor("Einkauf")

        composeRule.onNodeWithContentDescription("Share Einkauf").performClick()

        waitFor("Your Nextcloud did not tell who “Einkauf” is shared with. Try again later.")
        assertEquals(0, count(hasText("Sharing needs a connection to your Nextcloud.")))
        assertEquals(0, count(hasSetTextAction()))
    }

    @Test
    fun aRefusedShareSaysSoAndListsNobody() {
        start {
            runBlocking { taskLists.choose(lists.add("einkauf", "Einkauf")) }
            people()
            sharingApi.refuse = true
        }
        openShareScreen()
        search("alexa")
        waitFor("Alexandra")

        composeRule.onNodeWithContentDescription("Share with Alexandra").performClick()

        waitFor("“Einkauf” could not be shared with Alexandra.")
        composeRule.onNodeWithText("Not shared with anyone yet.").assertExists()
        composeRule.onNodeWithContentDescription("Share with Alexandra").assertExists()
        assertTrue(!runBlocking { app.taskLists.lists().first() }.single().sharedByMe)
    }

    // "Sharing a new list"

    @Test
    fun aNewListCanBeSharedRightAway() {
        start()
        openManageLists()
        waitFor("Your Nextcloud has no task lists yet", substring = true)
        createDrogerie()

        waitFor("Share “Drogerie” now?")
        composeRule.onNodeWithText("Share").performClick()

        waitFor("Share “Drogerie”")
        goBack()
        waitFor("Manage lists")
        assertEquals(0, count(hasText("Share “Drogerie” now?")))
    }

    @Test
    fun aNewListSkippedForSharingStaysUnshared() {
        start()
        openManageLists()
        waitFor("Your Nextcloud has no task lists yet", substring = true)
        createDrogerie()

        waitFor("Share “Drogerie” now?")
        composeRule.onNodeWithText("Not now").performClick()

        waitUntilGone("Share “Drogerie” now?")
        assertEquals(listOf("Drogerie"), runBlocking { app.taskLists.lists().first() }.map { it.name })
        assertTrue(app.sharingApi.shares.isEmpty())
        assertEquals(0, count(hasText("Share “Drogerie”")))
    }

    private fun createDrogerie() {
        composeRule.onNodeWithText("New list", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("Name").performTextInput("Drogerie")
        composeRule.onNodeWithText("Create").performClick()
    }

    private companion object {
        const val SERVER_ERROR = 500
    }
}
