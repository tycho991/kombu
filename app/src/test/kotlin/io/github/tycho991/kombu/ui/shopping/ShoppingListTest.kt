package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 3.2 of shopping-list: switching lists, groups, adding, ticking off, "Done" and the status line. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class ShoppingListTest : ShoppingTestBase() {
    private fun add(name: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(name)
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
    }

    private fun tick(name: String) {
        composeRule.onNode(isToggleable() and hasParent(hasText(name))).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun noListYetOffersManageLists() {
        start()

        waitFor("No list chosen yet", substring = true)
        composeRule.onNodeWithText("Manage lists").assertIsDisplayed()
    }

    @Test
    fun theTitleMenuSwitchesListsAndKombuRemembersTheLastOne() {
        start {
            chosen("einkauf", "Einkauf")
            chosen("drogerie", "Drogerie")
        }
        // Without a remembered list, the first chosen list opens.
        waitFor("Drogerie")

        composeRule.onNode(hasContentDescription("Switch list")).performClick()
        composeRule.onNodeWithText("Einkauf").performClick()

        waitUntilGone("Drogerie")
        composeRule.onNodeWithText("Einkauf").assertIsDisplayed()
        val einkauf = runBlocking { app.taskLists.lists().first() }.single { it.name == "Einkauf" }
        assertEquals(einkauf.localId, runBlocking { app.shopping.lastListId.first() })
    }

    @Test
    fun itemsAreGroupedByCategoryCatalogGroupsFirstWithTheRestLast() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch", "Kühlregal")
            item(list, "joghurt", "kühlregal")
            item(list, "Brot", "Bäcker")
            item(list, "Batterien")
        }
        waitFor("Batterien")

        val order = listOf(
            "Kühlregal",
            "joghurt",
            "Milch",
            "Bäcker",
            "Brot",
            "Without category",
            "Batterien",
        ).map(::top)
        assertEquals(order.sorted(), order)
    }

    @Test
    fun anItemAddedElsewhereAppearsWhileTheListIsOpen() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Nothing on the list", substring = true)

        item(list, "Eier")

        waitFor("Eier")
    }

    @Test
    fun severalItemsAreAddedInARowWithoutNetwork() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start { list = chosen("einkauf", "Einkauf") }
        waitFor("Add an item")

        add("  Milch ")
        waitFor("Milch")
        add("Brot")
        waitFor("Brot")

        assertEquals(setOf("Milch", "Brot"), items(list).map { it.summary }.toSet())
        assertTrue(items(list).all { it.state == TaskState.CREATED })
        // Each item asks for a sync once it is stored.
        waitForSyncCalls(2)
        assertEquals(2, app.sync.calls.count { it == "afterLocalChange" })
        add("   ")
        assertEquals(2, items(list).size)
    }

    @Test
    fun anItemAlreadyOnTheListIsNotAddedAgain() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }
        waitFor("Milch")

        add("milch")

        waitFor("Milch is already on the list")
        assertEquals(1, items(list).size)
    }

    @Test
    fun tickingOffMovesTheItemIntoDoneAndBack() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
            item(list, "Brot")
        }
        waitFor("Milch")

        tick("Milch")
        waitFor("Done (1)")
        // "Done" starts expanded, so the item shows below its header.
        assertTrue(top("Milch") > top("Done (1)"))
        assertTrue(top("Brot") < top("Done (1)"))
        assertTrue(items(list).single { it.summary == "Milch" }.completed)

        tick("Milch")

        waitUntilGone("Done (1)")
        assertTrue(top("Brot") < top("Milch"))
        assertTrue(items(list).none { it.completed })
    }

    @Test
    fun theDoneSectionCanBeCollapsed() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch") { copy(base = ics("milch", "Milch", done = true)) }
            item(list, "Brot")
        }
        waitFor("Done (1)")
        waitFor("Milch")

        composeRule.onNodeWithText("Hide").performClick()

        waitUntilGone("Milch")
        composeRule.onNodeWithText("Show").performClick()
        waitFor("Milch")
    }

    @Test
    fun itemsTickedOffMoreThanADayAgoAreNotShown() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch") { copy(base = ics("milch", "Milch", done = true)) }
            now += TWO_DAYS
            item(list, "Brot")
        }
        waitFor("Brot")

        assertEquals(0, count(hasText("Done", substring = true)))
        assertEquals(0, count(hasText("Milch")))
    }

    @Test
    fun theStatusLineShowsTheOfflineProblemAndThePendingChanges() {
        lateinit var list: io.github.tycho991.kombu.data.tasks.LocalTaskList
        start {
            list = chosen("einkauf", "Einkauf")
            listOf("Milch", "Brot", "Eier").forEach { item(list, it) }
        }
        waitFor("Eier")
        listOf("Milch", "Brot", "Eier").forEach { name ->
            tick(name)
        }
        waitFor("Done (3)")
        runBlocking { app.taskStore.recordProblem(SyncProblem.Offline) }

        waitFor("Offline · 3 changes waiting")
        waitForSyncCalls(3)
        assertEquals(3, app.sync.calls.count { it == "afterLocalChange" })
        composeRule.onNodeWithText("Sync now").performClick()
        assertTrue("syncNow" in app.sync.calls)
    }

    @Test
    fun theStatusLineShowsTheLastSyncAndConflicts() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(
                list,
                "Milch",
            ) {
                copy(
                    state = TaskState.CONFLICT,
                    conflict = io.github.tycho991.kombu.data.tasks.TaskConflict.BOTH_CHANGED,
                    server = base,
                )
            }
            runBlocking { taskStore.recordSuccess(now) }
        }

        waitFor("Synced", substring = true)
        waitFor("1 conflict", substring = true)
    }

    private companion object {
        const val TWO_DAYS = 2 * 24 * 60 * 60 * 1_000L
    }
}
