package io.github.tycho991.kombu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Sets `Dispatchers.Main` to [dispatcher] for a view-model test and stops the test's view models afterwards (design
 * D2 of ci-stability). View models a test registers with [track] have their scopes cancelled when the test finishes,
 * before `Dispatchers.Main` is reset; otherwise their database flows go on in the background and resume on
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

    override fun finished(description: Description) {
        viewModels.forEach { it.viewModelScope.cancel() }
        viewModels.clear()
        Dispatchers.resetMain()
    }
}
