package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.data.account.LogoutResult
import io.github.tycho991.kombu.data.recipes.SyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MainViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private val status = MutableStateFlow(SyncStatus())

    @Test
    fun showsLoginWhenSignedOut() {
        val viewModel = main.track(MainViewModel(FakeAccountService(), status))

        assertEquals(MainUiState.SignedOut(offlineLogoutNotice = false), viewModel.state.value)
    }

    @Test
    fun showsTheSignedInAccount() {
        val viewModel = main.track(MainViewModel(FakeAccountService(signedIn = testCredentials), status))

        assertEquals(MainUiState.SignedIn("https://cloud.example.com", "alex"), viewModel.state.value)
    }

    @Test
    fun countsTheChangesALogoutWouldLose() {
        val viewModel = main.track(MainViewModel(FakeAccountService(signedIn = testCredentials), status))

        status.value = SyncStatus(pendingCount = 2, conflictCount = 1)

        assertEquals(3, (viewModel.state.value as MainUiState.SignedIn).unsyncedChanges)
    }

    @Test
    fun logoutOnlineShowsNoNotice() {
        val viewModel = main.track(MainViewModel(FakeAccountService(signedIn = testCredentials), status))

        viewModel.logout()

        assertEquals(MainUiState.SignedOut(offlineLogoutNotice = false), viewModel.state.value)
    }

    @Test
    fun logoutOfflineShowsTheNoticeUntilDismissed() {
        val accounts = FakeAccountService(signedIn = testCredentials).apply { logoutResult = LogoutResult.LOCAL_ONLY }
        val viewModel = main.track(MainViewModel(accounts, status))

        viewModel.logout()
        assertEquals(MainUiState.SignedOut(offlineLogoutNotice = true), viewModel.state.value)

        viewModel.dismissOfflineLogoutNotice()
        assertEquals(MainUiState.SignedOut(offlineLogoutNotice = false), viewModel.state.value)
    }
}
