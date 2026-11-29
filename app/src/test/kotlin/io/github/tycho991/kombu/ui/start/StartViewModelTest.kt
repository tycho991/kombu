package io.github.tycho991.kombu.ui.start

import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.ui.FakeSyncControl
import io.github.tycho991.kombu.ui.MainDispatcherRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StartViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private val status = MutableStateFlow(SyncStatus())
    private val sync = FakeSyncControl()

    @Test
    fun combinesTheStoredStatusWithTheRunningState() = runTest {
        val viewModel = main.track(StartViewModel(status, sync))

        status.value = SyncStatus(recipeCount = 5)
        sync.running.value = true

        assertEquals(StartUiState(SyncStatus(recipeCount = 5), running = true), viewModel.state.first { it.running })
    }

    @Test
    fun syncNowAsksTheScheduler() {
        main.track(StartViewModel(status, sync)).syncNow()

        assertEquals(listOf("syncNow"), sync.calls)
    }
}
