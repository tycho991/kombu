package io.github.tycho991.kombu.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 1.2 of settings-menu: the shared overflow menu (spec app-settings, "Settings from every area"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class AreaMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val chosen = mutableListOf<String>()

    private fun show(vararg labels: String) {
        composeRule.setContent {
            KombuTheme {
                AreaMenu(
                    entries = labels.map { label -> AreaMenuEntry(label, onClick = { chosen += label }) },
                    onSettings = { chosen += "settings" },
                )
            }
        }
        composeRule.onNodeWithContentDescription("More options").performClick()
    }

    private fun top(text: String) = composeRule.onNodeWithText(text).getUnclippedBoundsInRoot().top

    @Test
    fun `the entries come first, then a line and Settings`() {
        show("First", "Second")

        assertTrue(top("First") < top("Second"))
        val divider = composeRule.onNodeWithTag(AREA_MENU_DIVIDER_TAG).getUnclippedBoundsInRoot().top
        assertTrue(top("Second") < divider)
        assertTrue(divider < top("Settings"))
    }

    @Test
    fun `without entries only Settings is offered`() {
        show()

        composeRule.onAllNodesWithTag(AREA_MENU_DIVIDER_TAG).assertCountEquals(0)
        composeRule.onNodeWithText("Settings").performClick()
        assertEquals(listOf("settings"), chosen)
    }

    @Test
    fun `choosing an entry runs it and closes the menu`() {
        show("First")

        composeRule.onNodeWithText("First").performClick()

        assertEquals(listOf("First"), chosen)
        composeRule.onAllNodesWithText("Settings").assertCountEquals(0)
    }

    @Test
    fun `a choice tells whether it is the chosen one`() {
        composeRule.setContent {
            KombuTheme {
                AreaMenu(
                    entries = listOf(
                        AreaMenuEntry("By name", onClick = {}, selected = true),
                        AreaMenuEntry("By last change", onClick = {}, selected = false),
                    ),
                    onSettings = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("More options").performClick()

        composeRule.onNode(hasText("By name") and isSelected()).assertExists()
        composeRule.onNode(hasText("By last change") and isNotSelected()).assertExists()
        composeRule.onNode(hasText("Settings") and isSelectable()).assertDoesNotExist()
    }

    @Test
    fun `choosing Settings runs its callback`() {
        show("First")

        composeRule.onNodeWithText("Settings").performClick()

        assertEquals(listOf("settings"), chosen)
    }

    @Test
    fun `a double tap runs an entry once`() {
        show("First")

        composeRule.onNodeWithText("Settings").performTouchInput {
            click()
            advanceEventTime(50)
            click()
        }

        assertEquals(listOf("settings"), chosen)
    }
}
