package io.github.tycho991.kombu.githubclient

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.IOException

/**
 * Signs in to GitHub with the device flow of a GitHub App and creates issues (design D2 and D4 of
 * in-app-bug-reporter). The device flow needs no client secret; requests carry a `User-Agent` of `Kombu` and, where
 * signed in, the user's token.
 *
 * @param webBase the address of github.com, where the device flow runs; tests point it at a local server.
 * @param apiBase the REST API's base address; tests point it at a local server.
 */
public class GitHubClient(
    private val http: OkHttpClient,
    private val webBase: HttpUrl = "https://github.com/".toHttpUrl(),
    private val apiBase: HttpUrl = "https://api.github.com/".toHttpUrl(),
) {
    /** Asks for a device code for the GitHub App [clientId]. */
    public suspend fun requestCode(clientId: String): CodeResult {
        val form = FormBody.Builder().add("client_id", clientId).build()
        return try {
            call(webRequest("login/device/code", form)) { response ->
                when {
                    response.code in CLIENT_ERRORS -> CodeResult.Refused

                    !response.isSuccessful -> CodeResult.Unreachable

                    else -> json.decodeFromString<DeviceCodeAnswer>(response.body.string()).let {
                        CodeResult.Code(it.deviceCode, it.userCode, it.verificationUri, it.expiresIn, it.interval)
                    }
                }
            }
        } catch (_: IOException) {
            CodeResult.Unreachable
        } catch (_: IllegalArgumentException) {
            // Also kotlinx.serialization's exceptions: an answer that cannot be read.
            CodeResult.Unreachable
        }
    }

    /**
     * Polls for the token of [code] until the user allows or refuses Kombu, the code expires, or [cancelled] says so.
     * It waits at least the interval GitHub asks for before each poll, longer after `slow_down`, and longer after a
     * poll that did not reach GitHub, which does not end the polling unless GitHub stays out of reach for five
     * minutes. A [repositoryId] limits the token to that repository. A wait can last 15 seconds, so a caller that
     * wants to stop at once cancels the coroutine as well as setting [cancelled].
     *
     * @param clock the time in epoch milliseconds.
     * @param delay waits the given milliseconds.
     */
    public suspend fun awaitToken(
        clientId: String,
        code: CodeResult.Code,
        repositoryId: Long?,
        clock: () -> Long = System::currentTimeMillis,
        delay: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
        cancelled: () -> Boolean = { false },
    ): TokenResult {
        val deadline = clock() + code.expiresInSeconds * MILLIS
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("device_code", code.deviceCode)
            .add("grant_type", DEVICE_GRANT)
            .apply { repositoryId?.let { add("repository_id", it.toString()) } }
            .build()
        val polling = Polling(code.intervalSeconds)
        var outcome: TokenResult? = null
        while (outcome == null) {
            if (!cancelled()) delay(polling.waitMillis())
            outcome = when {
                cancelled() -> TokenResult.Cancelled
                clock() >= deadline -> if (polling.failing) TokenResult.Unreachable else TokenResult.Expired
                else -> polling.next(token(form, clock), clock())
            }
        }
        return outcome
    }

    /**
     * The state of one polling loop. A poll that does not reach GitHub, for example because Android cut the network
     * of Kombu while the user was in the browser, does not end the sign-in: as RFC 8628 asks, the next poll waits
     * twice as long, up to [MAX_BACKOFF_SECONDS], until a poll gets an answer again. Only when the polls have failed
     * for [MAX_FAILING_MILLIS] does the sign-in end as unreachable, so that a lasting outage does not leave the user
     * waiting until the code runs out.
     */
    private class Polling(var interval: Long) {
        private var failures = 0
        private var failingSince = 0L

        val failing: Boolean get() = failures > 0

        fun waitMillis(): Long {
            val backoff = maxOf(interval, DEFAULT_INTERVAL_SECONDS) shl minOf(failures, MAX_DOUBLINGS)
            return maxOf(interval, if (failing) minOf(backoff, MAX_BACKOFF_SECONDS) else 0) * MILLIS
        }

        fun next(answer: TokenAnswer, now: Long): TokenResult? {
            val failedBefore = failing
            if (answer == TokenAnswer.Lost) {
                if (!failing) failingSince = now
                failures++
            } else {
                failures = 0
            }
            return when (answer) {
                is TokenAnswer.Token -> TokenResult.Signed(answer.token)

                // A poll whose answer was lost may have redeemed the code; the next poll then reads as expired.
                is TokenAnswer.Failed -> if (failedBefore && answer.result == TokenResult.Expired) {
                    TokenResult.Unreachable
                } else {
                    answer.result
                }

                is TokenAnswer.Wait -> {
                    interval = answer.interval ?: (interval + SLOW_DOWN_SECONDS)
                    null
                }

                TokenAnswer.Lost -> TokenResult.Unreachable.takeIf { now - failingSince >= MAX_FAILING_MILLIS }

                TokenAnswer.Pending -> null
            }
        }
    }

    /** Renews a token with its [refreshToken], which needs no client secret for a token from the device flow. */
    public suspend fun refresh(
        clientId: String,
        refreshToken: String,
        clock: () -> Long = System::currentTimeMillis,
    ): RefreshResult {
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        return when (val answer = token(form, clock)) {
            is TokenAnswer.Token -> RefreshResult.Renewed(answer.token)

            is TokenAnswer.Failed -> if (answer.result == TokenResult.Unreachable) {
                RefreshResult.Unreachable
            } else {
                RefreshResult.Refused
            }

            TokenAnswer.Lost -> RefreshResult.Unreachable

            else -> RefreshResult.Refused
        }
    }

    /** The ID of [repository], `owner/name`, read without signing in. */
    public suspend fun repositoryId(repository: String): LookupResult<Long> =
        lookup(apiRequest("repos/$repository", token = null)) { json.decodeFromString<RepositoryAnswer>(it).id }

    /** The login of the user signed in with [token]. */
    public suspend fun login(token: String): LookupResult<String> =
        lookup(apiRequest("user", token)) { json.decodeFromString<UserAnswer>(it).login }

    /**
     * Creates an issue with [title] and [body] in [repository], `owner/name`, as the user signed in with [token]. It
     * sends nothing else, since GitHub drops labels from users without push access (design D10), and never retries by
     * itself.
     */
    public suspend fun createIssue(token: String, repository: String, title: String, body: String): IssueResult {
        val content = json.encodeToString(IssueRequest.serializer(), IssueRequest(title, body))
        val request = apiRequest("repos/$repository/issues", token)
            .newBuilder()
            .post(content.toRequestBody(JSON_TYPE))
            .build()
        return try {
            call(request) { response ->
                when (response.code) {
                    HTTP_CREATED -> json.decodeFromString<IssueAnswer>(response.body.string()).let {
                        IssueResult.Created(it.number, it.url)
                    }

                    HTTP_UNAUTHORIZED -> IssueResult.Unauthorized

                    HTTP_FORBIDDEN, HTTP_NOT_FOUND, HTTP_UNPROCESSABLE -> IssueResult.Refused

                    HTTP_GONE -> IssueResult.IssuesDisabled

                    else -> IssueResult.Unreachable
                }
            }
        } catch (_: IOException) {
            IssueResult.Offline
        } catch (_: IllegalArgumentException) {
            IssueResult.Unreachable
        }
    }

    private suspend fun <T> lookup(request: Request, read: (String) -> T): LookupResult<T> = try {
        call(request) { response ->
            when {
                response.code == HTTP_UNAUTHORIZED -> LookupResult.Unauthorized
                !response.isSuccessful -> LookupResult.Unreachable
                else -> LookupResult.Found(read(response.body.string()))
            }
        }
    } catch (_: IOException) {
        LookupResult.Unreachable
    } catch (_: IllegalArgumentException) {
        LookupResult.Unreachable
    }

    /**
     * Asks the token endpoint once. A broken connection, a server error, a timeout or a rate limit is [TokenAnswer.Lost],
     * worth another try. An answer that is not GitHub's JSON, as from a captive portal, is unreachable for good.
     */
    private suspend fun token(form: FormBody, clock: () -> Long): TokenAnswer = try {
        call(webRequest("login/oauth/access_token", form)) { response ->
            when {
                response.code in TRANSIENT_CLIENT_ERRORS -> TokenAnswer.Lost
                response.code in CLIENT_ERRORS -> TokenAnswer.Failed(TokenResult.Refused)
                !response.isSuccessful -> TokenAnswer.Lost
                else -> json.decodeFromString<AccessTokenAnswer>(response.body.string()).toAnswer(clock())
            }
        }
    } catch (_: IOException) {
        TokenAnswer.Lost
    } catch (_: IllegalArgumentException) {
        TokenAnswer.Failed(TokenResult.Unreachable)
    }

    private suspend fun <T> call(request: Request, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(request).executeAsync().use(read)
    }

    private fun webRequest(path: String, form: FormBody): Request = Request.Builder()
        .url(webBase.resolve(path) ?: throw IOException("Bad address"))
        .header("Accept", "application/json")
        .header("User-Agent", USER_AGENT)
        .post(form)
        .build()

    private fun apiRequest(path: String, token: String?): Request = Request.Builder()
        .url(apiBase.resolve(path) ?: throw IOException("Bad address"))
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", API_VERSION)
        .header("User-Agent", USER_AGENT)
        .apply { token?.let { header("Authorization", "Bearer $it") } }
        .build()

    private companion object {
        const val USER_AGENT = "Kombu"

        /** The REST API version Kombu was written against. */
        const val API_VERSION = "2022-11-28"
        const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
        const val MILLIS = 1000L
        const val SLOW_DOWN_SECONDS = 5L
        const val DEFAULT_INTERVAL_SECONDS = 5L
        const val MAX_BACKOFF_SECONDS = 15L
        const val MAX_DOUBLINGS = 2
        const val MAX_FAILING_MILLIS = 5 * 60_000L
        const val HTTP_CREATED = 201
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_GONE = 410
        const val HTTP_UNPROCESSABLE = 422
        val CLIENT_ERRORS = 400..499

        /** Request timeout and too many requests: the next poll may get through. */
        val TRANSIENT_CLIENT_ERRORS = setOf(408, 429)
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** One answer of the token endpoint, before the loop decides what it means. */
private sealed interface TokenAnswer {
    data class Token(val token: GitHubToken) : TokenAnswer

    data object Pending : TokenAnswer

    /** The poll did not get GitHub's answer: no network, a server error, a timeout or a rate limit. */
    data object Lost : TokenAnswer

    data class Wait(val interval: Long?) : TokenAnswer

    data class Failed(val result: TokenResult) : TokenAnswer
}

@Serializable
private data class DeviceCodeAnswer(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Long = 900,
    val interval: Long = 5,
)

@Serializable
private data class AccessTokenAnswer(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("refresh_token_expires_in") val refreshExpiresIn: Long? = null,
    val error: String? = null,
    val interval: Long? = null,
) {
    fun toAnswer(now: Long): TokenAnswer = when {
        accessToken != null -> TokenAnswer.Token(
            GitHubToken(
                accessToken = accessToken,
                expiresAt = expiresIn?.let { now + it * MILLIS_PER_SECOND },
                refreshToken = refreshToken,
                refreshExpiresAt = refreshExpiresIn?.let { now + it * MILLIS_PER_SECOND },
            ),
        )

        error == "authorization_pending" -> TokenAnswer.Pending

        error == "slow_down" -> TokenAnswer.Wait(interval)

        error in EXPIRED_CODES -> TokenAnswer.Failed(TokenResult.Expired)

        error == "access_denied" -> TokenAnswer.Failed(TokenResult.Denied)

        // device_flow_disabled, incorrect_client_credentials, unsupported_grant_type, bad_refresh_token and anything
        // GitHub may add: refused.
        else -> TokenAnswer.Failed(TokenResult.Refused)
    }
}

@Serializable
private data class RepositoryAnswer(val id: Long)

@Serializable
private data class UserAnswer(val login: String)

@Serializable
private data class IssueRequest(val title: String, val body: String)

@Serializable
private data class IssueAnswer(val number: Int, @SerialName("html_url") val url: String)

private val EXPIRED_CODES = setOf("expired_token", "token_expired", "bad_verification_code")

private const val MILLIS_PER_SECOND = 1000L
