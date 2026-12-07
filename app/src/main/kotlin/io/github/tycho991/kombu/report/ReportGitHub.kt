package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.githubclient.CodeResult
import io.github.tycho991.kombu.githubclient.GitHubClient
import io.github.tycho991.kombu.githubclient.IssueResult
import io.github.tycho991.kombu.githubclient.LookupResult
import io.github.tycho991.kombu.githubclient.RefreshResult
import io.github.tycho991.kombu.githubclient.TokenResult

/** What the reporter asks of GitHub, for the configured GitHub App and repository; tests pass a fake. */
interface ReportGitHub {
    /** The ID of the report repository, which limits the token to it. */
    suspend fun repositoryId(): LookupResult<Long>

    /** A new device code. */
    suspend fun requestCode(): CodeResult

    /** Waits until the user allowed or refused Kombu for [code], or [cancelled] says so. */
    suspend fun awaitToken(code: CodeResult.Code, repositoryId: Long?, cancelled: () -> Boolean): TokenResult

    /** Renews a token with its [refreshToken]. */
    suspend fun refresh(refreshToken: String): RefreshResult

    /** The login of the user signed in with [token]. */
    suspend fun login(token: String): LookupResult<String>

    /** Creates the issue [title] with [body] in the report repository. */
    suspend fun createIssue(token: String, title: String, body: String): IssueResult
}

/** [ReportGitHub] through [client] for the GitHub App [clientId] and the report [repository], `owner/name`. */
class GitHubReportBackend(
    private val client: GitHubClient,
    private val clientId: String,
    private val repository: String,
) : ReportGitHub {
    override suspend fun repositoryId(): LookupResult<Long> = client.repositoryId(repository)

    override suspend fun requestCode(): CodeResult = client.requestCode(clientId)

    override suspend fun awaitToken(code: CodeResult.Code, repositoryId: Long?, cancelled: () -> Boolean): TokenResult =
        client.awaitToken(clientId, code, repositoryId, cancelled = cancelled)

    override suspend fun refresh(refreshToken: String): RefreshResult = client.refresh(clientId, refreshToken)

    override suspend fun login(token: String): LookupResult<String> = client.login(token)

    override suspend fun createIssue(token: String, title: String, body: String): IssueResult =
        client.createIssue(token, repository, title, body)
}
