package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tasks 3.3 and 3.4 of shopping-list: item details, read-only and gone lists, and item conflicts. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class ItemDetailsAndConflictTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList

    private fun open(name: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun givingACategoryMovesTheItemIntoItsGroup() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Seife", "Drogerie")
            item(list, "Batterien")
        }

        open("Batterien")
        waitFor("Category")
        composeRule.onNode(hasSetTextAction() and hasText("Category", substring = true)).performTextInput("Drog")
        // The group header and the offered category both read "Drogerie"; the offer is the last one.
        waitFor("Drogerie")
        composeRule.onAllNodes(hasText("Drogerie")).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        composeRule.onNodeWithText("Done").performClick()

        waitUntilGone("Without category")
        assertEquals(listOf("Drogerie"), items(list).single { it.summary == "Batterien" }.categories)
        assertTrue("afterLocalChange" in app.sync.calls)
    }

    @Test
    fun renamingAndClearingTheCategoryAreStored() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", "Kühlregal")
        }

        open("Milch")
        composeRule.onNode(hasSetTextAction() and hasText("Milch")).performTextClearance()
        composeRule.onNode(hasSetTextAction() and hasText("Name", substring = true)).performTextInput("Hafermilch")
        composeRule.onNode(hasSetTextAction() and hasText("Kühlregal")).performTextClearance()
        composeRule.onNodeWithText("Done").performClick()

        // The typed name shows before it is stored; wait for the store, then check what it holds.
        waitUntilGone("Done")
        composeRule.waitUntil(5_000) { items(list).single().summary == "Hafermilch" }
        val stored = items(list).single()
        assertEquals("Hafermilch", stored.summary)
        assertEquals(emptyList<String>(), stored.categories)
    }

    @Test
    fun deletingCanBeUndone() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
        }

        open("Brot")
        composeRule.onNodeWithText("Delete").performClick()
        waitFor("Brot deleted")
        composeRule.onNodeWithText("Undo").performClick()

        waitFor("Brot")
        assertEquals(TaskState.SYNCED, items(list).single().state)
    }

    @Test
    fun deletingWithoutUndoDeletesTheItem() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
        }

        open("Brot")
        composeRule.onNodeWithText("Delete").performClick()
        waitUntilGone("Brot deleted")

        composeRule.waitUntil(10_000) { items(list).isEmpty() }
        assertEquals(TaskState.DELETED, runBlocking { app.taskStore.tasks(list.localId) }.single().state)
    }

    @Test
    fun aListSharedReadOnlyCanOnlyBeRead() {
        start {
            list = chosen("geteilt", "Geteilt", writable = false)
            item(list, "Spülmittel")
        }

        waitFor("This list can only be read", substring = true)
        assertEquals(0, count(hasText("Add an item")))
        composeRule.onNode(isToggleable() and hasParent(hasText("Spülmittel"))).assertIsNotEnabled()
        open("Spülmittel")
        assertEquals(0, count(hasText("Delete")))
    }

    @Test
    fun aListNoLongerSharedOffersToStopUsingIt() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") { copy(local = ics("milch", "Milch", done = true), state = TaskState.CHANGED) }
            runBlocking { taskStore.replaceList(list, list.copy(state = TaskListState.GONE)) }
        }

        waitFor("no longer in your Nextcloud", substring = true)
        composeRule.onNodeWithText("Stop using").performClick()
        waitFor("1 change that is not uploaded yet", substring = true)
        composeRule.onAllNodes(hasText("Stop using"))[1].performClick()

        waitFor("No list chosen yet", substring = true)
    }

    @Test
    fun aRefusedChangeIsMarkedAsNotUploaded() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") {
                copy(local = ics("milch", "Milch"), state = TaskState.CHANGED, uploadError = TaskUploadError.READ_ONLY)
            }
        }

        waitFor("Not uploaded")
        open("Milch")
        waitFor("because the list can only be read now", substring = true)
    }

    @Test
    fun aConflictIsMarkedAndDecidedInItsView() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") {
                copy(
                    local = ics("milch", "Vollmilch"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = ics("milch", "Hafermilch"),
                    serverEtag = "\"2\"",
                )
            }
        }

        waitFor("Changed on two devices – tap to decide")
        open("Vollmilch")
        waitFor("Hafermilch")
        composeRule.onNodeWithText("This device").assertIsDisplayed()
        composeRule.onNodeWithText("Take the server's").performClick()

        // The decision closes the conflict view; the store is written apart from the screen, so wait for it too.
        waitUntilGone("Take the server's")
        waitFor("Hafermilch")
        waitUntilGone("Changed on two devices – tap to decide")
        composeRule.waitUntil(5_000) { items(list).single().state != TaskState.CONFLICT }
        val stored = items(list).single()
        assertEquals("Hafermilch" to TaskState.SYNCED, stored.summary to stored.state)
        assertNull(stored.conflict)
    }

    @Test
    fun aDeletionConflictSaysWhoDeletedAndRefusesAMovedServerVersion() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Eier") {
                copy(
                    local = ics("eier", "Bio-Eier"),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.DELETED_ON_SERVER,
                )
            }
        }

        open("Bio-Eier")
        waitFor("Someone else deleted this item", substring = true)
        waitFor("Deleted")
        val seen = runBlocking { app.taskStore.tasks(list.localId) }.single()
        runBlocking {
            app.taskStore.replace(seen, seen.copy(server = ics("eier", "Freiland-Eier"), serverEtag = "\"3\""))
        }
        composeRule.onNodeWithText("Keep mine").performClick()

        waitFor("changed again while you were looking", substring = true)
        waitFor("changed here and by someone else in different ways", substring = true)
        waitFor("Freiland-Eier")
        composeRule.onNodeWithText("Keep mine").performClick()
        // The decision closes the conflict view; the store is written apart from the screen, so wait for it too.
        waitUntilGone("Keep mine")
        composeRule.waitUntil(5_000) { items(list).single().state != TaskState.CONFLICT }
        assertEquals(TaskState.CHANGED, items(list).single().state)
    }
}
