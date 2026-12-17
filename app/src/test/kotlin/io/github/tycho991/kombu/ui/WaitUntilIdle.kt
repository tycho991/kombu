package io.github.tycho991.kombu.ui

import androidx.compose.ui.test.junit4.ComposeTestRule

private const val POLL_MILLIS = 50L

/**
 * Waits up to [timeoutMillis] for [condition] and lets the main looper run in between, which `waitUntil` does not do
 * for a condition that reads no semantics nodes: work that another thread posts to the main looper, such as a view
 * model's coroutine after a DataStore write, runs only that way.
 */
fun ComposeTestRule.waitUntilIdle(what: String, timeoutMillis: Long = 5_000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    waitForIdle()
    while (!condition()) {
        check(System.currentTimeMillis() < deadline) { "Not within $timeoutMillis ms: $what" }
        Thread.sleep(POLL_MILLIS)
        waitForIdle()
    }
}
