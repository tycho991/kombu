package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.data.account.LogoutResult
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.ListStatus
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
    fun countsTheTaskChangesALogoutWouldLoseAndOpensTheAreaUsedLast() {
        val list = LocalTaskList(
            localId = 1,
            href = "https://cloud.example.org/list/",
            name = "Einkauf",
            color = null,
            writable = true,
        )
        val tasks = MutableStateFlow(
            TaskSyncStatus(null, null, listOf(ListStatus(list, open = 4, pending = 2, conflicts = 1))),
        )
        val viewModel = main.track(
            MainViewModel(FakeAccountService(signedIn = testCredentials), status, tasks, flowOf(Area.SHOPPING)),
        )

        status.value = SyncStatus(pendingCount = 1)

        val signedIn = viewModel.state.value as MainUiState.SignedIn
        assertEquals(4, signedIn.unsyncedChanges)
        assertEquals(Area.SHOPPING, signedIn.startArea)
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
