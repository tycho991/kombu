package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.AREA_BAR_TAG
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

    /** Task 4.4 of shared-list-names: the title and its menu show the share symbol (spec sharing). */
    @Test
    fun theTitleAndItsMenuMarkSharedLists() {
        start {
            runBlocking {
                val einkauf = app.lists.add("einkauf_shared_by_bob", "Einkauf", owned = false, ownerName = "Bob")
                app.taskLists.choose(einkauf)
                app.taskLists.choose(app.lists.add("drogerie", "Drogerie", sharedByMe = true))
                app.taskLists.choose(app.lists.add("baumarkt", "Baumarkt"))
            }
        }
        waitFor("Baumarkt")
        composeRule.onAllNodesWithContentDescription("Shared", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

        composeRule.onNode(hasContentDescription("Switch list")).performClick()

        val inMenu = hasAnyAncestor(isPopup())
        composeRule.onNode(hasContentDescription("Shared by Bob") and inMenu, useUnmergedTree = true).assertExists()
        composeRule.onNode(hasContentDescription("Shared by you") and inMenu, useUnmergedTree = true).assertExists()
        composeRule.onNode(hasText("Einkauf") and inMenu).performClick()
        waitUntilGone("Baumarkt")
        composeRule.onNodeWithContentDescription("Shared by Bob", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theTitleMenuOffersOnlyTheListsAndTheAreaMenuManagesThem() {
        start {
            chosen("einkauf", "Einkauf")
            chosen("drogerie", "Drogerie")
        }
        waitFor("Drogerie")

        composeRule.onNode(hasContentDescription("Switch list")).performClick()
        composeRule.onNode(hasText("Einkauf") and hasAnyAncestor(isPopup())).assertExists()
        composeRule.onNode(hasText("Manage lists") and hasAnyAncestor(isPopup())).assertDoesNotExist()
        composeRule.onNode(hasText("Einkauf") and hasAnyAncestor(isPopup())).performClick()

        composeRule.onNode(hasContentDescription("More options")).performClick()
        val manage = composeRule.onNode(hasText("Manage lists") and hasAnyAncestor(isPopup()))
        val settings = composeRule.onNode(hasText("Settings") and hasAnyAncestor(isPopup()))
        assertTrue(manage.getUnclippedBoundsInRoot().top < settings.getUnclippedBoundsInRoot().top)
        manage.performClick()
        waitUntil("the screen \"Manage lists\" shown") {
            count(hasText("Manage lists") and !hasAnyAncestor(isPopup())) > 0
        }
    }

    @Test
    fun withoutAListTheTitleOpensNoMenuAndSettingsAreStillOffered() {
        start()

        waitFor("No list chosen yet", substring = true)
        composeRule.onNode(hasContentDescription("Switch list")).assertDoesNotExist()
        // The empty state keeps its own way to the lists (spec shopping-list, "No list yet").
        composeRule.onNode(hasText("Manage lists") and !hasAnyAncestor(isPopup())).assertExists()
        composeRule.onNode(hasContentDescription("More options")).performClick()
        composeRule.onNode(hasText("Settings") and hasAnyAncestor(isPopup())).performClick()
        waitFor("Sign out")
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
        // The items may arrive and settle in more than one frame; read the order once all of them stand in it.
        val names = listOf("joghurt", "Milch", "Brot", "Batterien")
        waitUntilRead("all items in store order", { names.map(::top) }) { it == it.sorted() }
        assertEquals(
            listOf("kühlregal", "Kühlregal", "Bäcker", "Without category"),
            listOf("joghurt", "Milch", "Brot", "Batterien").map(::categoryOf),
        )
        assertNoGroupHeaders("Kühlregal", "Bäcker", "Without category")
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
    fun fieldAtTheBottom() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
            item(list, "Milch")
        }
        waitFor("Milch")

        // The field shows its hint until something is typed (spec "Field at the bottom").
        val field = composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithTag(AREA_BAR_TAG).getUnclippedBoundsInRoot()
        assertTrue(top("Einkauf") < top("Brot"))
        assertTrue(top("Milch") < top("Add an item"))
        assertTrue("field ends at ${field.bottom}, bar starts at ${bar.top}", field.bottom <= bar.top)
    }

    @Test
    fun anItemFarDownTheListIsScrolledToWhenAddedAgain() {
        start {
            val list = chosen("einkauf", "Einkauf")
            // One group per item: an index that still counted a header per group would scroll far past Zucker.
            (1..80).forEach { item(list, "Artikel %02d".format(it), "Kat %02d".format(it)) }
            item(list, "Zucker", "Kat 50")
        }
        waitFor("Artikel 01")
        assertEquals(0, count(hasText("Zucker")))

        add("zucker")

        waitFor("Zucker is already on the list")
        waitFor("Zucker")
        composeRule.onNodeWithText("Zucker").assertIsDisplayed()
    }

    @Test
    fun everyRowAnnouncesItsCategoryAlsoWhenDone() {
        start {
            val list = chosen("einkauf", "Einkauf")
            item(list, "Milch", "Kühlregal")
            item(list, "Joghurt", "Kühlregal")
            item(list, "Pfand", "Kasse")
            item(list, "Batterien")
        }
        waitFor("Batterien")

        assertEquals(
            listOf("Kühlregal", "Kühlregal", "Kasse", "Without category"),
            listOf("Milch", "Joghurt", "Pfand", "Batterien").map(::categoryOf),
        )

        tick("Milch")

        waitFor("Done (1)")
        assertEquals("Kühlregal", categoryOf("Milch"))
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

    private companion object {
        const val TWO_DAYS = 2 * 24 * 60 * 60 * 1_000L
    }
}
