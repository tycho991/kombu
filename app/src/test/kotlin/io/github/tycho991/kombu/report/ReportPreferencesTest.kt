package io.github.tycho991.kombu.report

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Task 5.2 of in-app-bug-reporter: the reporter switch and the prompted crash (design D9). */
class ReportPreferencesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val test by lazy { TestReporting(folder.root) }
    private val preferences get() = test.reporting.preferences

    @After
    fun close() = test.close()

    @Test
    fun theReporterIsOffByDefault() = runBlocking {
        assertFalse(preferences.enabled.first())
        assertNull(preferences.promptedCrashAt.first())
    }

    @Test
    fun turningItOnCountsEarlierCrashesAsPrompted() = runBlocking {
        preferences.setEnabled(true, now = 5_000L)

        assertTrue(preferences.enabled.first())
        assertEquals(5_000L, preferences.promptedCrashAt.first())
    }

    @Test
    fun turningItOnAgainWhileOnKeepsThePromptedTime() = runBlocking {
        preferences.setEnabled(true, now = 5_000L)
        preferences.setPromptedCrashAt(7_000L)

        preferences.setEnabled(true, now = 9_000L)

        assertEquals(7_000L, preferences.promptedCrashAt.first())
    }

    @Test
    fun offAndOnAgainForgetsCrashesFromWhileItWasOff() = runBlocking {
        preferences.setEnabled(true, now = 5_000L)
        preferences.setEnabled(false, now = 6_000L)
        preferences.setEnabled(true, now = 9_000L)

        assertEquals(9_000L, preferences.promptedCrashAt.first())
    }
}
