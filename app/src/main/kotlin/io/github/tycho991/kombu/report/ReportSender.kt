package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.bugreport.IssueText
import io.github.tycho991.kombu.githubclient.CodeResult
import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.githubclient.IssueResult
import io.github.tycho991.kombu.githubclient.LookupResult
import io.github.tycho991.kombu.githubclient.RefreshResult
import io.github.tycho991.kombu.githubclient.TokenResult

/**
 * Sends one confirmed report (design D2 and D4 of in-app-bug-reporter): signs in to GitHub with the device flow when
 * no sign-in is stored, renews a token shortly before it expires or once after a 401, and creates the issue. It
 * never retries by itself beyond that one renewal.
 *
 * @param showPhase shows a step of the way, such as the code to enter on GitHub.
 * @param cancelled whether the user stopped waiting for the sign-in.
 */
internal class ReportSender(
    private val reporting: Reporting,
    private val showPhase: (ReportPhase) -> Unit,
    private val cancelled: () -> Boolean,
) {
    /** Sends [text]: [ReportPhase.Sent], a [ReportPhase.Failed], or [ReportPhase.Draft] after a cancelled sign-in. */
    suspend fun send(text: IssueText): ReportPhase = when (val ready = readyAccount()) {
        is SignIn.Stopped -> ready.phase

        is SignIn.Done -> when (val result = create(ready.account, text)) {
            IssueResult.Unauthorized -> retryAfterRenewal(ready.account, text)
            else -> outcome(result)
        }
    }

    private suspend fun readyAccount(): SignIn {
        val stored = reporting.account.current()
        return when {
            stored == null -> signIn()
            stored.expiresSoon() -> renew(stored)
            else -> SignIn.Done(stored)
        }
    }

    private suspend fun create(account: GitHubAccount, text: IssueText): IssueResult =
        reporting.github.createIssue(account.token.accessToken, text.title, text.body)

    private suspend fun retryAfterRenewal(account: GitHubAccount, text: IssueText): ReportPhase =
        when (val renewed = renew(account)) {
            is SignIn.Stopped -> renewed.phase

            is SignIn.Done -> create(renewed.account, text).let { again ->
                if (again == IssueResult.Unauthorized) signInAgain().phase else outcome(again)
            }
        }

    private suspend fun outcome(result: IssueResult): ReportPhase = when (result) {
        is IssueResult.Created -> {
            reporting.drafts.clear()
            ReportPhase.Sent(result.number, result.url)
        }

        IssueResult.Unauthorized -> signInAgain().phase

        IssueResult.Refused -> ReportPhase.Failed(ReportFailure.REFUSED)

        IssueResult.IssuesDisabled -> ReportPhase.Failed(ReportFailure.ISSUES_DISABLED)

        IssueResult.Unreachable -> ReportPhase.Failed(ReportFailure.UNREACHABLE)

        IssueResult.Offline -> ReportPhase.Failed(ReportFailure.OFFLINE)
    }

    /** Forgets a sign-in GitHub no longer accepts, so that the retry signs in again. */
    private suspend fun signInAgain(): SignIn.Stopped {
        reporting.account.clear()
        return SignIn.Stopped(ReportPhase.Failed(ReportFailure.SIGN_IN_AGAIN))
    }

    private suspend fun renew(account: GitHubAccount): SignIn {
        val refreshToken = account.token.refreshToken ?: return signInAgain()
        return when (val result = reporting.github.refresh(refreshToken)) {
            is RefreshResult.Renewed -> {
                val renewed = account.copy(token = result.token)
                reporting.account.save(renewed)
                SignIn.Done(renewed)
            }

            RefreshResult.Refused -> signInAgain()

            RefreshResult.Unreachable -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.UNREACHABLE))
        }
    }

    /** Signs in with a token limited to the repository; without its ID, the sign-in stops (design D2). */
    private suspend fun signIn(): SignIn {
        val repositoryId = (reporting.github.repositoryId() as? LookupResult.Found)?.value
            ?: return SignIn.Stopped(ReportPhase.Failed(ReportFailure.UNREACHABLE))
        return when (val result = reporting.github.requestCode()) {
            is CodeResult.Code -> awaitSignIn(result, repositoryId)
            CodeResult.Refused -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.SIGN_IN_REFUSED))
            CodeResult.Unreachable -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.UNREACHABLE))
        }
    }

    private suspend fun awaitSignIn(code: CodeResult.Code, repositoryId: Long): SignIn {
        showPhase(ReportPhase.SigningIn(code.userCode, code.verificationUri))
        return when (val result = reporting.github.awaitToken(code, repositoryId, cancelled)) {
            is TokenResult.Signed -> SignIn.Done(signedIn(result.token))
            TokenResult.Denied -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.SIGN_IN_DENIED))
            TokenResult.Expired -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.CODE_EXPIRED))
            TokenResult.Refused -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.SIGN_IN_REFUSED))
            TokenResult.Unreachable -> SignIn.Stopped(ReportPhase.Failed(ReportFailure.UNREACHABLE))
            TokenResult.Cancelled -> SignIn.Stopped(ReportPhase.Draft)
        }
    }

    private suspend fun signedIn(token: GitHubToken): GitHubAccount {
        showPhase(ReportPhase.Working)
        val login = (reporting.github.login(token.accessToken) as? LookupResult.Found)?.value
        return GitHubAccount(token, login).also { reporting.account.save(it) }
    }

    private fun GitHubAccount.expiresSoon(): Boolean =
        token.expiresAt?.let { it - reporting.clock() < RENEW_BEFORE_MILLIS } ?: false

    /** How getting a usable sign-in ended. */
    private sealed interface SignIn {
        data class Done(val account: GitHubAccount) : SignIn

        data class Stopped(val phase: ReportPhase) : SignIn
    }

    private companion object {
        /** Renew a token that expires within five minutes, so that it does not expire while sending. */
        const val RENEW_BEFORE_MILLIS = 5 * 60_000L
    }
}
