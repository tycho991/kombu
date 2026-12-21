package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.ReportKind
import io.github.tycho991.kombu.bugreport.Screen
import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.githubclient.IssueResult
import io.github.tycho991.kombu.githubclient.LookupResult
import io.github.tycho991.kombu.githubclient.RefreshResult
import io.github.tycho991.kombu.githubclient.TokenResult
import io.github.tycho991.kombu.ui.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tasks 6.3 to 6.7 of in-app-bug-reporter: the report flow behind the sheet (design D2, D4, D8, D9), and task 1 of
 * crash-prompt-waits: the stored draft and the crash prompt with the sheet open.
 */
@RunWith(RobolectricTestRunner::class)
class ReporterViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val test by lazy { TestReporting(folder.root, now = 10_000L) }
    private val github get() = test.github
    private val reporting get() = test.reporting
    private val bug = ReportDraft(ReportKind.BUG, "List jumps", "It jumps.")

    @After
    fun close() = test.close()

    private fun model() = main.track(ReporterViewModel(reporting))

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met" }
            Thread.sleep(10)
        }
    }

    private val ReporterViewModel.phase get() = state.value.phase

    /**
     * Closes the sheet and waits until [ReporterViewModel.state] shows it closed. Loads resume on DataStore's threads
     * here, so the combined state can lag behind a close for a moment and still show the last draft as open; a test
     * that reopened at once would then take that stale phase for the new draft. The stored draft is not waited for.
     */
    private fun ReporterViewModel.closeAndSettle() {
        close()
        eventually { phase == ReportPhase.Closed }
    }

    /** Opens the sheet, writes [draft] and shows its preview. */
    private fun ReporterViewModel.previewOf(draft: ReportDraft = bug): ReporterViewModel = apply {
        open(Screen.SHOPPING_LIST)
        eventually { phase == ReportPhase.Draft }
        edit { draft }
        preview()
        eventually { phase is ReportPhase.Preview }
    }

    private fun ReporterViewModel.sendAndWait(): ReportPhase {
        confirm()
        eventually { phase is ReportPhase.Sent || phase is ReportPhase.Failed }
        return phase
    }

    private fun signedIn(token: GitHubToken = GitHubToken("ghu_stored", null, "ghr_stored", null)) =
        runBlocking { reporting.account.save(GitHubAccount(token, "octo")) }

    @Test
    fun aDraftSurvivesClosingAndANewViewModel() {
        val first = model()
        first.open(Screen.RECIPE_LIST)
        eventually { first.phase == ReportPhase.Draft }
        first.edit { bug }
        first.close()
        eventually { runBlocking { reporting.drafts.current() } == bug }

        val second = model()
        second.open(Screen.RECIPE_LIST)

        eventually { second.phase == ReportPhase.Draft && second.state.value.draft == bug }
    }

    /** Task 1.1 of crash-prompt-waits: reopening at once must not store the draft read before the last save over it. */
    @Test
    fun reopeningAtOnceKeepsTheLastEdit() {
        val model = model()
        repeat(REOPENINGS) { round ->
            model.open(Screen.RECIPE_LIST)
            eventually { model.phase == ReportPhase.Draft }
            model.edit { it.copy(title = "Round $round") }
            model.closeAndSettle()
            model.open(Screen.RECIPE_LIST)

            eventually { model.phase == ReportPhase.Draft }
            assertEquals("Round $round", model.state.value.draft.title)
            model.closeAndSettle()
        }
    }

    /** Task 1.1 of crash-prompt-waits: a sheet closed while its draft loads stays closed. */
    @Test
    fun aSheetClosedWhileItsDraftLoadsStaysClosed() {
        val model = model()
        model.open(Screen.RECIPE_LIST)
        model.close()

        // Queued behind the load on the store's lock, so it returns only after the load is through.
        runBlocking { reporting.drafts.load { it } }
        Thread.sleep(SETTLE_MILLIS)
        assertEquals(ReportPhase.Closed, model.phase)
    }

    @Test
    fun discardingEmptiesTheDraft() {
        val model = model()
        model.open(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }
        model.edit { bug }

        model.discard()

        eventually { runBlocking { reporting.drafts.current() } == null }
        assertEquals(ReportDraft(), model.state.value.draft)
    }

    @Test
    fun aWishLeavesStateAndLogOutUntilTurnedOn() {
        val wish = bug.withKind(ReportKind.WISH)

        assertFalse(wish.includeState)
        assertFalse(wish.includeLog)
        assertEquals(wish, wish.withKind(ReportKind.WISH))
        assertTrue(wish.withKind(ReportKind.BUG).includeState)
    }

    @Test
    fun aBlankTitleGivesNoPreview() {
        val model = model()
        model.open(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }
        model.edit { ReportDraft(title = "  ", description = "Something") }

        model.preview()

        Thread.sleep(100)
        assertEquals(ReportPhase.Draft, model.phase)
    }

    @Test
    fun theDescriptionIsCutAtItsLimit() {
        val model = model()
        model.open(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }

        model.edit { bug.copy(description = "x".repeat(ReportDraft.MAX_DESCRIPTION + 5)) }

        assertEquals(ReportDraft.MAX_DESCRIPTION, model.state.value.draft.description.length)
    }

    @Test
    fun thePreviewHoldsStateAndLogOnlyWhenIncluded() {
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.SHOPPING, 9_000L))
        val full = (model().previewOf().phase as ReportPhase.Preview).text

        assertEquals("List jumps", full.title)
        assertTrue(full.body.startsWith("It jumps."))
        assertTrue(full.body.contains("| Screen | shopping / shopping list |"))
        assertTrue(full.body.contains("<summary>Error log (1)</summary>"))
        assertTrue(full.body.trimEnd().endsWith("<!-- kombu-report: bug; app 0.2.0-dev.16 -->"))

        val bare = (model().previewOf(bug.copy(includeLog = false)).phase as ReportPhase.Preview).text
        assertTrue(bare.body.contains("App state"))
        assertFalse(bare.body.contains("Error log"))
    }

    @Test
    fun backFromThePreviewSendsNothingAndKeepsTheDraft() {
        val model = model().previewOf()

        model.back()

        assertEquals(ReportPhase.Draft, model.phase)
        assertEquals(bug, model.state.value.draft)
        assertTrue(github.calls.isEmpty())
    }

    @Test
    fun theFirstReportSignsInThenSends() {
        github.waitForSignIn()
        val model = model().previewOf()

        model.confirm()

        eventually { model.phase is ReportPhase.SigningIn }
        assertEquals(ReportPhase.SigningIn("WDJB-MJHT", "https://github.com/login/device"), model.phase)
        github.token.complete(TokenResult.Signed(GitHubToken("ghu_new", null, "ghr_new", null)))
        eventually { model.phase is ReportPhase.Sent }
        assertEquals(ReportPhase.Sent(42, "https://github.com/owner/repo/issues/42"), model.phase)
        assertEquals(listOf("repository", "code", "await 7", "login ghu_new", "issue ghu_new"), github.calls)
        assertEquals("octo", runBlocking { reporting.account.current() }?.login)
        eventually { runBlocking { reporting.drafts.current() } == null }
        assertEquals(ReportDraft(), model.state.value.draft)
    }

    @Test
    fun withoutTheRepositoryIdTheSignInStopsBeforeACode() {
        github.repositoryResult = LookupResult.Unreachable

        val result = model().previewOf().sendAndWait()

        assertEquals(ReportPhase.Failed(ReportFailure.UNREACHABLE), result)
        assertEquals(listOf("repository"), github.calls)
        assertEquals(null, runBlocking { reporting.account.current() })
        eventually { runBlocking { reporting.drafts.current() } == bug }
    }

    @Test
    fun whileSendingTheSheetNeitherClosesNorGoesBack() {
        signedIn()
        github.issueGate = CompletableDeferred()
        val model = model().previewOf()

        model.confirm()
        eventually { github.calls.contains("issue ghu_stored") }
        model.close()
        model.back()
        model.cancelSignIn()

        assertEquals(ReportPhase.Working, model.phase)
        github.issueGate.complete(Unit)
        eventually { model.phase is ReportPhase.Sent }
    }

    @Test
    fun aDeniedSignInSendsNothingAndKeepsTheDraft() {
        github.token = CompletableDeferred(TokenResult.Denied)

        val result = model().previewOf().sendAndWait()

        assertEquals(ReportPhase.Failed(ReportFailure.SIGN_IN_DENIED), result)
        assertTrue(github.sent.isEmpty())
        eventually { runBlocking { reporting.drafts.current() } == bug }
    }

    @Test
    fun anExpiredCodeOffersANewSignIn() {
        github.token = CompletableDeferred(TokenResult.Expired)
        val model = model().previewOf()

        assertEquals(ReportPhase.Failed(ReportFailure.CODE_EXPIRED), model.sendAndWait())
        github.token = CompletableDeferred(TokenResult.Signed(GitHubToken("ghu_new")))

        assertTrue(model.sendAndWait() is ReportPhase.Sent)
        assertEquals(2, github.calls.count { it == "code" })
    }

    @Test
    fun cancellingTheSignInReturnsToTheDraft() {
        github.waitForSignIn()
        val model = model().previewOf()
        model.confirm()
        // The sender shows SigningIn just before it hands GitHub its cancel check; wait for that too.
        eventually { model.phase is ReportPhase.SigningIn && "await 7" in github.calls }

        model.cancelSignIn()

        assertEquals(ReportPhase.Draft, model.phase)
        assertTrue(github.cancelled())
        assertTrue(github.sent.isEmpty())
    }

    @Test
    fun aStoredSignInSendsWithoutSigningIn() {
        signedIn()

        assertTrue(model().previewOf().sendAndWait() is ReportPhase.Sent)
        assertEquals(listOf("issue ghu_stored"), github.calls)
    }

    @Test
    fun aTokenAboutToExpireIsRenewedFirst() {
        signedIn(GitHubToken("ghu_old", expiresAt = test.now + 60_000L, refreshToken = "ghr_old"))

        assertTrue(model().previewOf().sendAndWait() is ReportPhase.Sent)
        assertEquals(listOf("refresh ghr_old", "issue ghu_renewed"), github.calls)
        assertEquals("ghu_renewed", runBlocking { reporting.account.current() }?.token?.accessToken)
    }

    @Test
    fun aRejectedTokenIsRenewedOnceAndSentAgain() {
        signedIn()
        github.issueResults.add(0, IssueResult.Unauthorized)

        assertTrue(model().previewOf().sendAndWait() is ReportPhase.Sent)
        assertEquals(listOf("issue ghu_stored", "refresh ghr_stored", "issue ghu_renewed"), github.calls)
    }

    @Test
    fun aRefusedRenewalAsksToSignInAgain() {
        signedIn()
        github.issueResults.add(0, IssueResult.Unauthorized)
        github.refreshResult = RefreshResult.Refused

        assertEquals(ReportPhase.Failed(ReportFailure.SIGN_IN_AGAIN), model().previewOf().sendAndWait())
        assertNull(runBlocking { reporting.account.current() })
        eventually { runBlocking { reporting.drafts.current() } == bug }
    }

    @Test
    fun aSecondRejectionAfterRenewalAsksToSignInAgain() {
        signedIn()
        github.issueResults.clear()
        github.issueResults.add(IssueResult.Unauthorized)

        assertEquals(ReportPhase.Failed(ReportFailure.SIGN_IN_AGAIN), model().previewOf().sendAndWait())
        assertNull(runBlocking { reporting.account.current() })
    }

    @Test
    fun everyFailureKeepsTheDraftAndOffersARetry() {
        signedIn()
        listOf(
            IssueResult.Offline to ReportFailure.OFFLINE,
            IssueResult.IssuesDisabled to ReportFailure.ISSUES_DISABLED,
            IssueResult.Refused to ReportFailure.REFUSED,
            IssueResult.Unreachable to ReportFailure.UNREACHABLE,
        ).forEach { (result, reason) ->
            github.issueResults.clear()
            github.issueResults.add(result)
            val model = model().previewOf()

            assertEquals(ReportPhase.Failed(reason), model.sendAndWait())
            eventually { runBlocking { reporting.drafts.current() } == bug }
        }
        val calls = github.calls.size
        Thread.sleep(200)
        assertEquals("nothing is sent in the background", calls, github.calls.size)

        github.issueResults.clear()
        github.issueResults.add(IssueResult.Created(43, "https://github.com/owner/repo/issues/43"))
        val model = model().previewOf()
        model.sendAndWait()
        assertEquals(ReportPhase.Sent(43, "https://github.com/owner/repo/issues/43"), model.phase)
    }

    @Test
    fun aRetryAfterAFailureSendsTheSameText() {
        signedIn()
        github.issueResults.add(0, IssueResult.Offline)
        val model = model().previewOf()

        assertEquals(ReportPhase.Failed(ReportFailure.OFFLINE), model.sendAndWait())
        assertTrue(model.sendAndWait() is ReportPhase.Sent)
        assertEquals(github.sent[0], github.sent[1])
    }

    /** Spec bug-reporting, "Crash prompt at the next start", scenario "Sheet open". */
    @Test
    fun aCrashFoundWhileTheSheetIsOpenIsPromptedWhenItCloses() {
        runBlocking { reporting.preferences.setEnabled(true, now = 1_000L) }
        val model = model()
        model.open(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 5_000L, crash = true))

        model.checkCrash()
        eventually { model.crashPromptWaiting }
        assertEquals(ReportPhase.Draft, model.phase)
        assertEquals(1_000L, runBlocking { reporting.preferences.promptedCrashAt.first() })
        model.close()

        eventually { model.phase == ReportPhase.CrashPrompt }
        eventually { runBlocking { reporting.preferences.promptedCrashAt.first() } == 5_000L }
    }

    /** Spec bug-reporting, "Crash prompt at the next start", scenario "Reported by hand". */
    @Test
    fun aHeldBackCrashIsStillAskedAboutAfterAReportSentByHand() {
        runBlocking { reporting.preferences.setEnabled(true, now = 1_000L) }
        signedIn()
        val model = model()
        model.open(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 5_000L, crash = true))
        model.checkCrash()
        eventually { model.crashPromptWaiting }

        // Set here, not left to the default, since the scenario is about a report with the error log.
        model.edit { bug.copy(includeLog = true) }
        model.preview()
        eventually { model.phase is ReportPhase.Preview }
        assertTrue(model.sendAndWait() is ReportPhase.Sent)
        assertTrue(github.sent.single().third.contains("IllegalStateException"))
        model.close()

        eventually { model.phase == ReportPhase.CrashPrompt }
        eventually { runBlocking { reporting.preferences.promptedCrashAt.first() } == 5_000L }
    }

    @Test
    fun aCrashIsPromptedOnceWhenTheReporterIsOn() {
        runBlocking { reporting.preferences.setEnabled(true, now = 1_000L) }
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 5_000L, crash = true))
        val model = model()

        model.checkCrash()

        eventually { model.phase == ReportPhase.CrashPrompt }
        // The prompted time is stored right after the prompt shows, so it may land a moment later.
        eventually { runBlocking { reporting.preferences.promptedCrashAt.first() } == 5_000L }
        model.reportCrash(Screen.RECIPE_LIST)
        eventually { model.phase == ReportPhase.Draft }
        assertEquals(ReportKind.BUG, model.state.value.draft.kind)
        assertTrue(model.state.value.draft.includeState && model.state.value.draft.includeLog)

        val again = model()
        again.checkCrash()
        Thread.sleep(200)
        assertEquals(ReportPhase.Closed, again.phase)
    }

    @Test
    fun aDeclinedCrashPromptDoesNotReturn() {
        runBlocking { reporting.preferences.setEnabled(true, now = 1_000L) }
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 5_000L, crash = true))
        val model = model()
        model.checkCrash()
        eventually { model.phase == ReportPhase.CrashPrompt }
        eventually { runBlocking { reporting.preferences.promptedCrashAt.first() } == 5_000L }

        model.close()
        model.checkCrash()

        Thread.sleep(200)
        assertEquals(ReportPhase.Closed, model.phase)
    }

    @Test
    fun aCrashWhileTheReporterWasOffIsNotPrompted() {
        test.errorLog.record(ErrorEntry.of(IllegalStateException("x"), Area.APP, 5_000L, crash = true))
        val off = model()
        off.checkCrash()
        Thread.sleep(200)
        assertEquals(ReportPhase.Closed, off.phase)

        runBlocking { reporting.preferences.setEnabled(true, now = 6_000L) }
        val on = model()
        on.checkCrash()
        Thread.sleep(200)
        assertEquals(ReportPhase.Closed, on.phase)
    }

    private companion object {
        /** Enough rounds that a save still running when the sheet reopens shows. */
        const val REOPENINGS = 50

        /** Long enough for the view model to act on a finished load. */
        const val SETTLE_MILLIS = 100L
    }
}
