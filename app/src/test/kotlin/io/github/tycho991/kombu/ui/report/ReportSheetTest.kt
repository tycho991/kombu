package io.github.tycho991.kombu.ui.report

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.Screen
import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.githubclient.IssueResult
import io.github.tycho991.kombu.githubclient.RefreshResult
import io.github.tycho991.kombu.githubclient.TokenResult
import io.github.tycho991.kombu.report.GitHubAccount
import io.github.tycho991.kombu.report.TestReporting
import io.github.tycho991.kombu.report.TrackScreen
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tasks 6.3 to 6.7 of in-app-bug-reporter: the report sheet, the preview, the GitHub sign-in, sending and the crash
 * prompt as the user sees them (spec bug-reporting).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w400dp-h2000dp")
class ReportSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val test by lazy { TestReporting(folder.root) }

    @Before
    fun setUpWork() = WorkManagerTestInitHelper.initializeTestWorkManager(
        ApplicationProvider.getApplicationContext(),
        Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
    )
    private val github get() = test.github
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val button = hasContentDescription("Report a bug or a wish")

    @After
    fun close() = test.close()

    private fun show(on: Boolean = true) {
        runBlocking { test.reporting.preferences.setEnabled(on, now = 0) }
        composeRule.setContent {
            KombuTheme {
                ReporterHost(test.reporting) {
                    TrackScreen(Screen.SHOPPING_LIST)
                    Text("Content")
                }
            }
        }
    }

    private fun waitFor(text: String, substring: Boolean = false) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun openSheet() {
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(button).performClick()
        waitFor("Preview and send")
    }

    private fun field(label: String): SemanticsNodeInteraction =
        composeRule.onNode(hasSetTextAction() and hasText(label))

    private fun include(label: String) = composeRule.onNode(isToggleable() and hasText(label, substring = true))

    private fun writeAndPreview(title: String = "List jumps", description: String = "It jumps.") {
        openSheet()
        field("Title").performTextInput(title)
        field("Description").performTextInput(description)
        composeRule.onNodeWithText("Preview and send").performClick()
        waitFor("This is what is sent")
    }

    private fun send() {
        composeRule.onNodeWithText("Send").performScrollTo().performClick()
    }

    private fun signedIn() = runBlocking {
        test.reporting.account.save(GitHubAccount(GitHubToken("ghu_stored", null, "ghr_stored", null), "octo"))
    }

    @Test
    fun aBlankTitleOffersNoSending() {
        show()
        openSheet()

        field("Description").performTextInput("Only a description")
        composeRule.onNodeWithText("Preview and send").assertIsNotEnabled()
        field("Title").performTextInput("A title")
        composeRule.onNodeWithText("Preview and send").assertIsEnabled()
    }

    @Test
    fun aBugIncludesStateAndLogAndAWishDoesNot() {
        show()
        openSheet()

        composeRule.onNodeWithText("Bug").assertIsSelected()
        include("Include the app state").assertIsOn()
        include("Include the error log").assertIsOn()
        composeRule.onNodeWithText("Wish").performClick()

        include("Include the app state").assertIsOff()
        include("Include the error log").assertIsOff()
        include("Include the error log").performClick()
        include("Include the error log").assertIsOn()
    }

    @Test
    fun thePreviewShowsEverythingAndBackKeepsTheDraft() {
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.SHOPPING, 500L))
        show()

        writeAndPreview()

        composeRule.onNodeWithText("Issues on GitHub are public: anyone can read this text.").assertExists()
        composeRule.onNode(hasText("List jumps")).assertExists()
        waitFor("It jumps.", substring = true)
        waitFor("<details><summary>App state</summary>", substring = true)
        waitFor("<details><summary>Error log (1)</summary>", substring = true)
        composeRule.onNodeWithText("Back").performClick()

        waitFor("Preview and send")
        field("Title").assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("List jumps")).assertExists()
        assertTrue(github.calls.isEmpty())
    }

    @Test
    fun aClosedDraftIsThereWhenTheSheetOpensAgain() {
        show()
        openSheet()
        field("Title").performTextInput("Kept")
        composeRule.onNode(hasContentDescription("Close")).performClick()

        openSheet()

        composeRule.onNode(hasSetTextAction() and hasText("Kept")).assertExists()
    }

    @Test
    fun discardingEmptiesTheSheet() {
        show()
        openSheet()
        field("Title").performTextInput("Gone soon")

        composeRule.onNodeWithText("Discard the draft").performClick()

        composeRule.onNode(hasSetTextAction() and hasText("Gone soon")).assertDoesNotExist()
        composeRule.onNodeWithText("Discard the draft").assertDoesNotExist()
    }

    @Test
    fun theFirstReportShowsAndCopiesTheCodeAndOpensGitHub() {
        github.waitForSignIn()
        show()
        writeAndPreview()

        send()

        waitFor("WDJB-MJHT")
        val clipboard = application.getSystemService(ClipboardManager::class.java)
        assertEquals("WDJB-MJHT", clipboard.primaryClip?.getItemAt(0)?.text.toString())
        val opened = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("https://github.com/login/device", opened.dataString)

        github.token.complete(TokenResult.Signed(GitHubToken("ghu_new")))
        waitFor("Sent as issue #42.")
        composeRule.onNodeWithText("Open issue").performClick()
        assertEquals("https://github.com/owner/repo/issues/42", shadowOf(application).nextStartedActivity.dataString)
    }

    @Test
    fun aDeniedOrExpiredSignInSaysSoAndKeepsTheDraft() {
        github.token = CompletableDeferred(TokenResult.Denied)
        show()
        writeAndPreview()

        send()
        waitFor("The sign-in was refused on GitHub. Nothing was sent, and the draft is kept.")

        github.token = CompletableDeferred(TokenResult.Expired)
        composeRule.onNodeWithText("Try again").performClick()
        waitFor("The code expired before it was entered. Try again to get a new one; the draft is kept.")
        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNode(hasSetTextAction() and hasText("List jumps")).assertExists()
    }

    @Test
    fun cancellingTheSignInReturnsToTheDraft() {
        github.waitForSignIn()
        show()
        writeAndPreview()
        send()
        waitFor("WDJB-MJHT")

        composeRule.onNodeWithText("Cancel").performClick()

        waitFor("Preview and send")
        assertTrue(github.sent.isEmpty())
    }

    @Test
    fun everyFailureIsExplainedWithARetry() {
        signedIn()
        show()
        writeAndPreview()
        listOf(
            IssueResult.Offline to "Not sent: there is no network. The draft is kept.",
            IssueResult.IssuesDisabled to "Not sent: the repository takes no issues. The draft is kept.",
            IssueResult.Refused to "Not sent: GitHub refused the report. The draft is kept.",
            IssueResult.Unreachable to "Not sent: GitHub could not be reached. The draft is kept.",
        ).forEachIndexed { index, (result, message) ->
            github.issueResults.clear()
            github.issueResults.add(result)
            if (index == 0) send() else composeRule.onNodeWithText("Try again").performClick()
            waitFor(message)
            assertNothingRunsInTheBackground()
        }
        github.issueResults.clear()
        github.issueResults.add(IssueResult.Created(7, "https://github.com/owner/repo/issues/7"))

        composeRule.onNodeWithText("Try again").performClick()

        waitFor("Sent as issue #7.")
        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        openSheet()
        composeRule.onNode(hasSetTextAction() and hasText("List jumps")).assertDoesNotExist()
    }

    /** After a failure, Kombu neither calls GitHub again by itself nor schedules work (spec bug-reporting). */
    private fun assertNothingRunsInTheBackground() {
        val calls = github.calls.size
        composeRule.mainClock.advanceTimeBy(MINUTE)
        composeRule.waitForIdle()
        assertEquals(calls, github.calls.size)
        val work = WorkManager.getInstance(application)
            .getWorkInfos(WorkQuery.fromStates(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING))
            .get()
        assertEquals(emptyList<WorkInfo>(), work)
    }

    @Test
    fun aRefusedRenewalAsksToSignInAgain() {
        signedIn()
        github.issueResults.add(0, IssueResult.Unauthorized)
        github.refreshResult = RefreshResult.Refused
        show()
        writeAndPreview()

        send()

        waitFor("The GitHub sign-in is no longer valid. Try again to sign in anew; the draft is kept.")
    }

    @Test
    fun afterACrashKombuOffersToReportIt() {
        runBlocking { test.reporting.preferences.setEnabled(true, now = 0) }
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 500L, crash = true))
        show()

        waitFor("Kombu ended unexpectedly")
        composeRule.onNodeWithText("Report").performClick()

        waitFor("Preview and send")
        composeRule.onNodeWithText("Bug").assertIsSelected()
        include("Include the error log").assertIsOn()
    }

    @Test
    fun aDeclinedCrashPromptClosesAndTheButtonStays() {
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 500L, crash = true))
        show()
        waitFor("Kombu ended unexpectedly")

        composeRule.onNodeWithText("Not now").performClick()

        composeRule.onNodeWithText("Kombu ended unexpectedly").assertDoesNotExist()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun withTheReporterOffACrashIsNotPrompted() {
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 500L, crash = true))
        show(on = false)

        waitFor("Content")
        composeRule.waitForIdle()
        Thread.sleep(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kombu ended unexpectedly").assertDoesNotExist()
        composeRule.onNode(button).assertDoesNotExist()
    }
}

private const val MINUTE = 60_000L
