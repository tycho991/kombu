package io.github.tycho991.kombu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Sets `Dispatchers.Main` to [dispatcher] for a view-model test and stops the test's view models afterwards (design
 * D2 of ci-stability). View models a test registers with [track] have their scopes cancelled and joined when the test
 * finishes, before `Dispatchers.Main` is reset; otherwise their database flows go on in the background and resume on
 * `Dispatchers.Main` while the next test replaces it.
 *
 * Use it with `@get:Rule(order = 0)`, so that it finishes after the class's `@After`, which may close the test app.
 */
// Dispatchers.setMain and UnconfinedTestDispatcher are the standard way to test viewModelScope.
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    private val viewModels = mutableListOf<ViewModel>()

    /** Registers [viewModel] to be stopped when the test finishes, and returns it. */
    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    /**
     * Stops the tracked view models now. A test whose view models write to the database on their own, such as the
     * cooking start a cooking view model records when it is created, calls this in its `@After` before closing the
     * test app: a write still running when the database closes would fail in the background and be reported by the
     * next test.
     */
    fun stopViewModels() {
        // Joined, not only cancelled: a flow that emits on another thread may still be resuming on Dispatchers.Main,
        // and resetting it meanwhile fails the test.
        try {
            runBlocking {
                // A view model that does not stop fails the test instead of leaving it flaky.
                withTimeout(JOIN_TIMEOUT_MILLIS) {
                    viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
                }
            }
        } finally {
            // Also after a timeout, so that the next test starts clean.
            viewModels.clear()
        }
    }

    override fun finished(description: Description) {
        try {
            stopViewModels()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val JOIN_TIMEOUT_MILLIS = 5_000L
    }
}
