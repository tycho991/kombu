package io.github.tycho991.kombu.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Review fix of thumb-reach-layout: closing the keyboard leaves the field, so its suggestions go (scenario "Leaving
 * the field"). Robolectric raises no keyboard and does not enter touch mode, where a cleared focus stays cleared, so
 * the test switches the keyboard itself and counts the requests to clear the focus; the device check covers the rest.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var keyboard by mutableStateOf(false)
    private var cleared = 0

    private val focus = object : FocusManager {
        override fun clearFocus(force: Boolean) {
            cleared++
        }

        override fun moveFocus(focusDirection: FocusDirection): Boolean = false
    }

    private fun switch(visible: Boolean) {
        composeRule.runOnUiThread { keyboard = visible }
        composeRule.waitForIdle()
    }

    @Test
    fun closingTheKeyboardLeavesTheField() {
        composeRule.setContent {
            CompositionLocalProvider(LocalFocusManager provides focus) {
                ClearFocusWhenKeyboardCloses(imeVisible = keyboard)
            }
        }
        composeRule.waitForIdle()
        assertEquals("before the keyboard opened", 0, cleared)

        switch(true)
        assertEquals("while the keyboard is open", 0, cleared)

        switch(false)
        assertEquals("after the keyboard closed", 1, cleared)
    }
}
