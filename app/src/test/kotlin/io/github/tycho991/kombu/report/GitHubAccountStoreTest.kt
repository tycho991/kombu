package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.cookbookclient.CookbookVersion
import io.github.tycho991.kombu.data.account.AccountApi
import io.github.tycho991.kombu.data.account.AccountLocalData
import io.github.tycho991.kombu.data.account.AccountRepository
import io.github.tycho991.kombu.data.account.CredentialStore
import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.nextcloudauth.AccountInfo
import io.github.tycho991.kombu.nextcloudauth.LoginSession
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.nextcloudauth.ServerAddress
import io.github.tycho991.kombu.nextcloudauth.ServerStatus
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Task 5.1 of in-app-bug-reporter: the GitHub sign-in store (design D3). */
class GitHubAccountStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val test by lazy { TestReporting(folder.root) }
    private val key get() = test.key
    private val account = GitHubAccount(GitHubToken("ghu_abc", 1_000L, "ghr_def", 2_000L), "octo")

    private fun dataStore(name: String) = test.dataStore(name)

    @After
    fun close() = test.close()

    @Test
    fun aSignInSurvivesARoundTripWithTheTokensEncrypted() = runBlocking {
        val store = GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key)

        assertNull(store.current())
        store.save(account)

        assertEquals(account, store.current())
        val bytes = File(folder.root, "$GITHUB_ACCOUNT_DATASTORE_NAME.preferences_pb").readText(Charsets.ISO_8859_1)
        assertFalse(bytes.contains("ghu_abc"))
        assertFalse(bytes.contains("ghr_def"))
    }

    @Test
    fun aSignInWithoutExpiryOrLoginRoundTrips() = runBlocking {
        val store = GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key)
        val plain = GitHubAccount(GitHubToken("ghu_plain"))

        store.save(account)
        store.save(plain)

        assertEquals(plain, store.current())
    }

    @Test
    fun anUndecryptableSignInIsDeletedAndCountsAsSignedOut() = runBlocking {
        val data = dataStore(GITHUB_ACCOUNT_DATASTORE_NAME)
        GitHubAccountStore(data, key).save(account)

        val withOtherKey = GitHubAccountStore(data, SoftwareKey())

        assertNull(withOtherKey.current())
        assertNull(GitHubAccountStore(data, key).current())
    }

    @Test
    fun signingOutDeletesTheSignIn() = runBlocking {
        val store = GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key)
        store.save(account)

        store.clear()

        assertNull(store.account.first())
    }

    @Test
    fun signingOutOfNextcloudLeavesTheGitHubSignIn() = runBlocking {
        val github = GitHubAccountStore(dataStore(GITHUB_ACCOUNT_DATASTORE_NAME), key)
        github.save(account)
        val credentials = CredentialStore(dataStore("account"), key)
        credentials.save(
            NextcloudCredentials(ServerAddress.of("https://cloud.example.org".toHttpUrl()), "alex", "app-password"),
        )

        AccountRepository(OfflineApi(), credentials, NoLocalData).logout()

        assertNull(credentials.credentials.first())
        assertEquals(account, github.current())
    }

    private object NoLocalData : AccountLocalData {
        override suspend fun unsyncedCount(): Int = 0

        override suspend fun clearAll() = Unit

        override suspend fun credentialsAccepted() = Unit
    }

    private class OfflineApi : AccountApi {
        private val offline = NextcloudResult.Failure(NextcloudError.Unreachable)

        override suspend fun checkServer(address: ServerAddress): NextcloudResult<ServerStatus> = offline

        override suspend fun startLogin(address: ServerAddress): NextcloudResult<LoginSession> = offline

        override suspend fun awaitApproval(session: LoginSession, wakeUps: ReceiveChannel<Unit>) = offline

        override suspend fun verifyAccount(credentials: NextcloudCredentials): NextcloudResult<AccountInfo> = offline

        override suspend fun checkCookbook(credentials: NextcloudCredentials): NextcloudResult<CookbookVersion> =
            offline

        override suspend fun revokeAppPassword(credentials: NextcloudCredentials): NextcloudResult<Unit> = offline
    }
}
