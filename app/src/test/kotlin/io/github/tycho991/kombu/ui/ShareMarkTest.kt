package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 4.2 of shared-list-names: the share symbol for the three states and its description in English and German (spec
 * sharing, "The share symbol is announced").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ShareMarkTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun showAll() = composeRule.setContent {
        Column {
            SharedName("Einkauf", owned = false, ownerName = "Sam", sharedByMe = false)
            SharedName("Haushalt", owned = true, ownerName = null, sharedByMe = true)
            SharedName("Vorrat", owned = false, ownerName = null, sharedByMe = false)
            SharedName("Drogerie", owned = true, ownerName = null, sharedByMe = false)
        }
    }

    @Test
    fun theSymbolNamesWhoSharesTheList() {
        showAll()

        composeRule.onNodeWithContentDescription("Shared by Sam").assertExists()
        composeRule.onNodeWithContentDescription("Shared by you").assertExists()
        composeRule.onNodeWithContentDescription("Shared by another account").assertExists()
        composeRule.onAllNodesWithContentDescription("Shared", substring = true).assertCountEquals(3)
        composeRule.onNodeWithText("Drogerie").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun theSymbolIsAnnouncedInGerman() {
        showAll()

        composeRule.onNodeWithContentDescription("Geteilt von Sam").assertExists()
        composeRule.onNodeWithContentDescription("Von dir geteilt").assertExists()
        composeRule.onNodeWithContentDescription("Von einem anderen Konto geteilt").assertExists()
        composeRule.onAllNodesWithContentDescription("geteilt", substring = true, ignoreCase = true)
            .assertCountEquals(3)
    }
}
