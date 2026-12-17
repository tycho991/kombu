package io.github.tycho991.kombu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Task 2.1 of ci-stability: the rule stops tracked view models before it resets `Dispatchers.Main`. */
class MainDispatcherRuleTest {
    private class Probe : ViewModel()

    private val description = Description.createTestDescription(MainDispatcherRuleTest::class.java, "probe")

    /** Whether a coroutine launched on `Dispatchers.Main` runs at once, as on the unconfined test dispatcher. */
    private fun mainRunsAtOnce(): Boolean {
        var ran = false
        val scope = CoroutineScope(Dispatchers.Main)
        runCatching { scope.launch { ran = true } }
        scope.cancel()
        return ran
    }

    @Test
    fun aTrackedViewModelStopsAndMainIsResetWhenTheTestFinishes() {
        val rule = MainDispatcherRule()
        lateinit var probe: Probe
        val untracked = Probe()
        var mainWasSet = false

        rule.apply(
            object : Statement() {
                override fun evaluate() {
                    probe = rule.track(Probe())
                    mainWasSet = mainRunsAtOnce()
                    assertTrue(probe.viewModelScope.isActive)
                }
            },
            description,
        ).evaluate()

        assertTrue(mainWasSet)
        assertFalse(probe.viewModelScope.isActive)
        assertTrue(untracked.viewModelScope.isActive)
        assertFalse(mainRunsAtOnce())
        untracked.viewModelScope.cancel()
        // The launch on the reset Dispatchers.Main is also reported to the next test scope of this JVM; take that
        // report here, so that it does not fail whichever test runs next.
        runCatching { runTest {} }
    }
}
