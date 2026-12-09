package io.github.tycho991.kombu.ui.account

import io.github.tycho991.kombu.githubclient.GitHubToken
import io.github.tycho991.kombu.report.GitHubAccount
import io.github.tycho991.kombu.report.TestReporting
import io.github.tycho991.kombu.ui.MainDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 5.2 of in-app-bug-reporter: what the reporter's settings do with the stores. */
@RunWith(RobolectricTestRunner::class)
class ReporterSettingsViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val test by lazy { TestReporting(folder.root, now = 4_000L) }
    private val collecting = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun close() {
        collecting.cancel()
        test.close()
    }

    private fun model() = main.track(ReporterSettingsViewModel(test.reporting)).also { model ->
        collecting.launch { model.state.collect {} }
    }

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met" }
            Thread.sleep(10)
        }
    }

    @Test
    fun turningTheReporterOnStoresIt() = runBlocking {
        val model = model()
        eventually { model.state.value == ReporterSettingsState() }

        model.setEnabled(true)

        eventually { model.state.value.on }
        assertTrue(test.reporting.preferences.enabled.first())
        assertEquals(4_000L, test.reporting.preferences.promptedCrashAt.first())
    }

    @Test
    fun signingOutDeletesTheSignIn() = runBlocking {
        test.reporting.account.save(GitHubAccount(GitHubToken("ghu_abc"), "octo"))
        val model = model()
        eventually { model.state.value.login == "octo" }

        model.signOut()

        eventually { model.state.value == ReporterSettingsState(signedOut = true) }
        assertNull(test.reporting.account.current())

        // Signing in again with the next report ends the hint.
        test.reporting.account.save(GitHubAccount(GitHubToken("ghu_new"), "octo"))
        eventually { model.state.value == ReporterSettingsState(signedIn = true, login = "octo") }

        // GitHub refuses that sign-in later and Kombu forgets it: the user did not sign out.
        test.reporting.account.clear()
        eventually { model.state.value == ReporterSettingsState() }
    }
}
