package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.githubclient.CodeResult
import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.githubclient.IssueResult
import io.github.tycho991.kombu.githubclient.LookupResult
import io.github.tycho991.kombu.githubclient.RefreshResult
import io.github.tycho991.kombu.githubclient.TokenResult
import kotlinx.coroutines.CompletableDeferred
import java.util.Collections

/** GitHub for the reporter's tests: answers what the test sets and records what was asked. */
class FakeReportGitHub : ReportGitHub {
    val code = CodeResult.Code("dev-code", "WDJB-MJHT", "https://github.com/login/device", 900, 5)

    @Volatile
    var codeResult: CodeResult = code

    @Volatile
    var repositoryResult: LookupResult<Long> = LookupResult.Found(7L)

    /** The sign-in's answer; a test may complete it later to hold the sign-in open. */
    @Volatile
    var token = CompletableDeferred<TokenResult>(TokenResult.Signed(GitHubToken("ghu_new", null, "ghr_new", null)))

    @Volatile
    var refreshResult: RefreshResult = RefreshResult.Renewed(GitHubToken("ghu_renewed", null, "ghr_renewed", null))

    private val created = IssueResult.Created(42, "https://github.com/owner/repo/issues/42")

    /** The answers to creating issues, in order; the last one repeats. */
    val issueResults: MutableList<IssueResult> = Collections.synchronizedList(mutableListOf<IssueResult>(created))
    val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val sent: MutableList<Triple<String, String, String>> = Collections.synchronizedList(mutableListOf())

    /** The cancel check of the last sign-in; set from the sender's thread and read from the test's. */
    @Volatile
    var cancelled: () -> Boolean = { false }

    /** Holds the creation of issues until a test completes it. */
    @Volatile
    var issueGate = CompletableDeferred(Unit)

    fun waitForSignIn() {
        token = CompletableDeferred()
    }

    override suspend fun repositoryId(): LookupResult<Long> {
        calls += "repository"
        return repositoryResult
    }

    override suspend fun requestCode(): CodeResult = codeResult.also { calls += "code" }

    override suspend fun awaitToken(code: CodeResult.Code, repositoryId: Long, cancelled: () -> Boolean): TokenResult {
        // The check first: a test that sees the call may cancel at once and read the check right after.
        this.cancelled = cancelled
        calls += "await $repositoryId"
        return token.await()
    }

    override suspend fun refresh(refreshToken: String): RefreshResult =
        refreshResult.also { calls += "refresh $refreshToken" }

    override suspend fun login(token: String): LookupResult<String> =
        LookupResult.Found("octo").also { calls += "login $token" }

    override suspend fun createIssue(token: String, title: String, body: String): IssueResult {
        calls += "issue $token"
        issueGate.await()
        sent += Triple(token, title, body)
        return synchronized(issueResults) {
            if (issueResults.size > 1) issueResults.removeAt(0) else issueResults.single()
        }
    }
}
