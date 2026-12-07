package io.github.tycho991.kombu.githubclient

/**
 * A GitHub sign-in: the token that sends reports, and the one that renews it when token expiration is on.
 *
 * @property accessToken the user access token, `ghu_…`.
 * @property expiresAt when [accessToken] expires, in epoch milliseconds, or `null` when it does not.
 * @property refreshToken the token that renews [accessToken], `ghr_…`, or `null` when it does not expire.
 * @property refreshExpiresAt when [refreshToken] expires, in epoch milliseconds, or `null`.
 */
public data class GitHubToken(
    val accessToken: String,
    val expiresAt: Long? = null,
    val refreshToken: String? = null,
    val refreshExpiresAt: Long? = null,
) {
    /** Hides the tokens, so that a log or an error message never shows them. */
    override fun toString(): String = "GitHubToken(expiresAt=$expiresAt, refreshExpiresAt=$refreshExpiresAt)"
}

/** The answer to a request for a device code. */
public sealed interface CodeResult {
    /**
     * The code to show (design D2 of in-app-bug-reporter).
     *
     * @property deviceCode the code Kombu polls with; never shown.
     * @property userCode the code the user enters on GitHub, such as `WDJB-MJHT`.
     * @property verificationUri the page where the user enters [userCode].
     * @property expiresInSeconds how long the codes are valid.
     * @property intervalSeconds how long to wait at least between two polls.
     */
    public data class Code(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val expiresInSeconds: Long,
        val intervalSeconds: Long,
    ) : CodeResult {
        /** Hides the device code, which is as good as a password until it expires. */
        override fun toString(): String = "Code(userCode=$userCode, verificationUri=$verificationUri)"
    }

    /** GitHub refused, such as for a wrong client ID or the device flow being off. */
    public data object Refused : CodeResult

    /** GitHub could not be reached, or its answer could not be read. */
    public data object Unreachable : CodeResult
}

/** How waiting for the user's permission ended. */
public sealed interface TokenResult {
    /**
     * The user allowed Kombu.
     *
     * @property token the sign-in.
     */
    public data class Signed(val token: GitHubToken) : TokenResult

    /** The user refused Kombu's access. */
    public data object Denied : TokenResult

    /** The code expired before the user allowed Kombu. */
    public data object Expired : TokenResult

    /** GitHub refused the sign-in, such as for a configuration error of the GitHub App. */
    public data object Refused : TokenResult

    /** GitHub could not be reached, or its answer could not be read. */
    public data object Unreachable : TokenResult

    /** The user cancelled the sign-in in Kombu. */
    public data object Cancelled : TokenResult
}

/** How renewing a token ended. */
public sealed interface RefreshResult {
    /**
     * The token was renewed.
     *
     * @property token the new sign-in.
     */
    public data class Renewed(val token: GitHubToken) : RefreshResult

    /** GitHub refused to renew it: the user must sign in again. */
    public data object Refused : RefreshResult

    /** GitHub could not be reached, or its answer could not be read. */
    public data object Unreachable : RefreshResult
}

/** The answer to looking something up. */
public sealed interface LookupResult<out T> {
    /**
     * It was found.
     *
     * @property value what was found.
     */
    public data class Found<T>(val value: T) : LookupResult<T>

    /** The token was not accepted. */
    public data object Unauthorized : LookupResult<Nothing>

    /** GitHub could not be reached, refused, or its answer could not be read. */
    public data object Unreachable : LookupResult<Nothing>
}

/** How creating an issue ended (design D4 of in-app-bug-reporter). */
public sealed interface IssueResult {
    /**
     * The issue was created.
     *
     * @property number its number in the repository.
     * @property url its page on github.com.
     */
    public data class Created(val number: Int, val url: String) : IssueResult

    /** The token was not accepted: renew it, or sign in again. */
    public data object Unauthorized : IssueResult

    /** GitHub refused the report: the app is not installed, access was revoked, or it was taken for spam. */
    public data object Refused : IssueResult

    /** The repository takes no issues. */
    public data object IssuesDisabled : IssueResult

    /** GitHub answered with an error of its own, or its answer could not be read. */
    public data object Unreachable : IssueResult

    /** There is no network. */
    public data object Offline : IssueResult
}
