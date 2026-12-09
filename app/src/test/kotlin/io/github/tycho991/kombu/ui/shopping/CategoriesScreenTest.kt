package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 5.2 of item-details-redesign: the category screen (spec "Managing the categories of a list" and after). */
@RunWith(RobolectricTestRunner::class)
// The default width, as in the household tests: at 400 or 411 dp, Robolectric never lets Compose become idle while a
// dialog with a text field is open.
@Config(qualifiers = "en-h1400dp")
class CategoriesScreenTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList
    private lateinit var batterien: LocalTask

    /** Three items with `Kasse`, one with `Baumarkt` and one in a catalog group, in a list that may be written. */
    private fun startWithCategories(writable: Boolean = true) = start {
        list = chosen("einkauf", "Einkauf", writable)
        item(list, "Kaugummi", "Kasse")
        batterien = item(list, "Batterien", "Kasse")
        item(list, "Zeitschrift", "Kasse")
        item(list, "Schrauben", "Baumarkt")
        item(list, "Hackfleisch", "Meat & fish")
    }

    /** Opens the category screen through the gear in the details of [item]. */
    private fun openCategories(item: String = "Kaugummi") {
        waitFor(item)
        composeRule.onNodeWithText(item).performClick()
        waitFor("Category")
        composeRule.onNode(hasContentDescription("Manage categories")).performScrollTo().performClick()
        waitFor("Own categories")
        waitFor("Kasse")
    }

    /** The action [label] of the own category at [index]; the own categories are sorted, `Baumarkt` before `Kasse`. */
    private fun action(label: String, index: Int) =
        composeRule.onAllNodes(hasContentDescription(label) and hasClickAction())[index]

    private fun categoriesBySummary() = items(list).associate { it.summary to it.categories }

    @Test
    fun ownCategoriesAreListedWithTheirItemsAndActions() {
        startWithCategories()
        openCategories()

        waitFor("3 items")
        waitFor("1 item")
        composeRule.onNodeWithText("List “Einkauf”").assertExists()
        // Groups are not own categories: Meat & fish has a switch below, not a row with a count.
        assertEquals(2, count(hasContentDescription("Rename") and hasClickAction()))
        assertEquals(2, count(hasContentDescription("Remove") and hasClickAction()))
        assertEquals(CatalogGroup.entries.size, count(isToggleable()))
    }

    @Test
    fun aReadOnlyListOffersNoActionsButStillTheSwitches() {
        startWithCategories(writable = false)
        openCategories()

        waitFor("This list can only be read, so its categories cannot be changed.")
        assertEquals(0, count(hasContentDescription("Rename")))
        assertEquals(0, count(hasContentDescription("Remove")))
        assertEquals(CatalogGroup.entries.size, count(isToggleable()))
    }

    @Test
    fun renamingChangesEveryItemAndAsksForASync() {
        startWithCategories()
        openCategories()

        action("Rename", index = 1).performClick()
        composeRule.onNodeWithTag(RENAME_FIELD_TAG).performTextReplacement("An der Kasse")
        composeRule.onNode(hasText("Rename") and hasClickAction()).performClick()

        waitFor("3 items changed")
        waitUntilRead("Kasse renamed", ::categoriesBySummary) { categories ->
            listOf("Kaugummi", "Batterien", "Zeitschrift").all { categories[it] == listOf("An der Kasse") }
        }
        assertEquals(listOf("Baumarkt"), categoriesBySummary()["Schrauben"])
        assertTrue(items(list).filter { "An der Kasse" in it.categories }.all { it.state == TaskState.CHANGED })
        waitForSyncCalls()
    }

    @Test
    fun renamingToAnExistingNameSaysSoAndMergesBoth() {
        startWithCategories()
        openCategories()

        action("Rename", index = 0).performClick()
        composeRule.onNodeWithTag(RENAME_FIELD_TAG).performTextReplacement("kasse")
        waitFor("“Kasse” exists already. Both become one category.")
        composeRule.onNode(hasText("Rename") and hasClickAction()).performClick()

        waitFor("4 items")
        assertEquals(1, count(hasContentDescription("Rename") and hasClickAction()))
        assertEquals(listOf("kasse"), categoriesBySummary()["Schrauben"])
    }

    @Test
    fun anItemInConflictIsLeftOutAndPointedOut() {
        startWithCategories()
        turnIntoConflict(batterien)
        openCategories()

        action("Rename", index = 1).performClick()
        composeRule.onNodeWithTag(RENAME_FIELD_TAG).performTextReplacement("An der Kasse")
        composeRule.onNode(hasText("Rename") and hasClickAction()).performClick()

        waitFor("2 items changed, 1 item left out because of a conflict")
        val categories = categoriesBySummary()
        assertEquals(listOf("Kasse"), categories["Batterien"])
        assertEquals(listOf("An der Kasse"), categories["Kaugummi"])
    }

    @Test
    fun removingAsksFirstNamingTheCount() {
        startWithCategories()
        openCategories()

        action("Remove", index = 0).performClick()
        waitFor("Remove “Baumarkt” from 1 item?")
        composeRule.onNode(hasText("Remove") and hasClickAction()).performClick()

        waitFor("1 item changed")
        waitUntilRead("Baumarkt removed", ::categoriesBySummary) { it["Schrauben"] == emptyList<String>() }
        waitUntilGone("Baumarkt")
        assertEquals(listOf("Kasse"), categoriesBySummary()["Kaugummi"])
    }

    @Test
    fun cancellingTheQuestionChangesNothing() {
        startWithCategories()
        openCategories()
        val before = items(list)

        action("Remove", index = 1).performClick()
        waitFor("Remove “Kasse” from 3 items?")
        composeRule.onNode(hasText("Cancel") and hasClickAction()).performClick()

        waitUntilGone("Remove “Kasse” from 3 items?")
        assertHoldsFor("no item changed") { items(list) == before }
    }

    @Test
    fun aGroupCanBeHiddenAndShownAgain() {
        startWithCategories()
        openCategories()
        val switch = composeRule.onAllNodes(isToggleable())[CatalogGroup.MEAT_FISH.ordinal]

        switch.performClick()
        waitUntilRead("Meat & fish hidden", { runBlocking { app.shopping.hiddenGroups.first() } }) {
            it == setOf(CatalogGroup.MEAT_FISH)
        }
        switch.performClick()
        waitUntilRead("Meat & fish shown", { runBlocking { app.shopping.hiddenGroups.first() } }) { it.isEmpty() }

        goBack()
        waitFor("Kaugummi")
    }
}
