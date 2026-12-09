package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 3.3 and 3.4 of shopping-list: item details, read-only and gone lists, and item conflicts; task 2.1 of
 * atomic-item-edits: the details in one write; tasks 4.2, 4.4 and 5.1 of item-details-redesign: the new layout, the
 * category grid and the gear.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class ItemDetailsAndConflictTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList

    private fun open(name: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        composeRule.waitForIdle()
    }

    /** The symbol of [category] in the grid of the open details. */
    private fun cell(category: String) = composeRule.onNode(hasContentDescription(category) and isSelectable())

    private fun wheel() = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG)

    /** Adds [name] as a new category with the button after the grid. */
    private fun addCategory(name: String) {
        composeRule.onNode(hasContentDescription("New category")).performScrollTo().performClick()
        composeRule.onNodeWithTag(NEW_CATEGORY_TAG).performTextInput(name)
        composeRule.onNode(hasText("Add") and hasClickAction() and hasAnyAncestor(hasTestTag(DETAILS_TAG)))
            .performClick()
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
        // The grid names the group in the app language and stores that name (spec "Choosing a category in the grid").
        cell("Personal care").performClick()
        closeDetails()

        // The badge, not a group header, names the category now (design D5 of shopping-list-layout).
        waitForCategory("Batterien", "Personal care")
        assertEquals(listOf("Personal care"), items(list).single { it.summary == "Batterien" }.categories)
        waitForSyncCalls()
    }

    @Test
    fun theOpenDetailsKeepAChosenCategoryAcrossAConfigurationChange() {
        start(restorable = true) {
            list = chosen("einkauf", "Einkauf")
            item(list, "Ingwer", "Fruit & vegetables", "125 g")
        }

        open("Ingwer")
        waitFor("Category")
        cell("Fruit & vegetables").assertIsSelected()
        cell("Personal care").performClick()
        // A change of the font size rebuilds the screen from its saved state while the details are open.
        restoration.emulateSavedInstanceStateRestore()
        // The rebuilt screen loads the catalogs again; until then the grid is empty.
        waitUntil("grid shown again") { count(hasContentDescription("Personal care") and isSelectable()) > 0 }

        cell("Personal care").assertIsSelected()
        cell("Fruit & vegetables").assertIsNotSelected()
        closeDetails()
        waitUntilRead("category stored", { items(list).single() }) { it.categories == listOf("Personal care") }
        assertEquals("125 g", items(list).single().quantity)
        waitForSyncCalls()
    }

    @Test
    @Config(qualifiers = "en-w400dp-h640dp")
    fun onASmallScreenTheDetailsOpenFully() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Batterien")
        }

        open("Batterien")

        // A half-open sheet would leave the quantity below the screen, behind the navigation bar on a phone.
        composeRule.onNodeWithTag(DELETE_ITEM_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).assertIsDisplayed()
    }

    @Test
    fun theDeleteButtonIsBesideTheNameAndThereIsNoDoneButton() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
        }

        open("Brot")

        val name = composeRule.onNode(hasSetTextAction() and hasText("Brot")).getBoundsInRoot()
        val delete = composeRule.onNodeWithTag(DELETE_ITEM_TAG).getBoundsInRoot()
        assertTrue("delete after the name", delete.left >= name.right)
        assertTrue("delete in the name's row", delete.top < name.bottom && delete.bottom > name.top)
        assertEquals(0, count(hasText("Done")))
    }

    @Test
    fun closingTheDetailsStoresThem() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }

        open("Milch")
        wheel().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        closeDetails()

        waitUntilRead("quantity stored", { items(list).single() }) { it.quantity == "2" }
        waitForSyncCalls()
    }

    @Test
    fun turningTheWheelKeepsTheOtherEdits() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Batterien")
        }

        open("Batterien")
        cell("Personal care").performClick()
        // A tap on the wheel after another edit must not bring back the details as they were when they opened.
        composeRule.onNodeWithTag(wheelCellTag(2)).performClick()
        waitFor("Personal care")
        closeDetails()

        waitUntilRead("category and quantity stored", { items(list).single() }) {
            it.categories == listOf("Personal care") && it.quantity == "2"
        }
    }

    @Test
    fun choosingTheChosenCategoryAgainClearsIt() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Apfelsaft")
        }

        open("Apfelsaft")
        cell("Drinks").performClick()
        cell("Drinks").assertIsSelected()
        waitFor("Drinks")
        cell("Drinks").performClick()
        cell("Drinks").assertIsNotSelected()
        // The heading says that there is no category; the item's badge says so as well.
        assertTrue(count(hasText("Without category")) >= 1)
    }

    @Test
    fun aGroupNameInTheOtherLanguageMarksItsGroupAndStays() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Joghurt", "Kühlregal")
        }

        open("Joghurt")
        cell("Cold shelf").assertIsSelected()
        closeDetails()

        assertHoldsFor("the category unchanged") { items(list).single().categories == listOf("Kühlregal") }
    }

    @Test
    fun aNewCategoryIsChosenAndAnExistingOneIsReused() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Wechselgeld", "Kasse")
            item(list, "Schrauben")
            item(list, "Batterien")
        }

        open("Schrauben")
        addCategory("Baumarkt")
        cell("Baumarkt").assertIsSelected()
        closeDetails()
        waitUntilRead("Baumarkt stored", { items(list).single { it.summary == "Schrauben" } }) {
            it.categories == listOf("Baumarkt")
        }

        open("Batterien")
        addCategory("kasse")
        cell("Kasse").assertIsSelected()
        assertEquals(1, count(hasContentDescription("Kasse") and isSelectable()))
        assertEquals(0, count(hasContentDescription("kasse") and isSelectable()))
    }

    @Test
    fun aHiddenGroupIsLeftOutUnlessItIsTheItemsGroup() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
            item(list, "Hackfleisch", "Meat & fish")
            runBlocking { shopping.setGroupHidden(CatalogGroup.MEAT_FISH, hidden = true) }
        }

        open("Brot")
        waitFor("Category")
        assertEquals(0, count(hasContentDescription("Meat & fish") and isSelectable()))
        closeDetails()

        open("Hackfleisch")
        cell("Meat & fish").assertIsSelected()
    }

    @Test
    fun theGearStoresTheDetailsAndOpensTheCategories() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch")
        }

        open("Milch")
        wheel().performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        composeRule.onNode(hasContentDescription("Manage categories")).performScrollTo().performClick()

        waitFor("Own categories")
        waitUntilRead("quantity stored", { items(list).single() }) { it.quantity == "3" }
    }

    @Test
    fun closingWithoutChangesKeepsFurtherCategoriesAndWhatASyncBrought() {
        lateinit var milch: LocalTask
        start {
            list = chosen("einkauf", "Einkauf")
            milch = item(list, "Milch", quantity = "1 l") {
                val todo = checkNotNull(VTodo.parse(checkNotNull(base))).apply { categories = listOf("Kasse", "Bio") }
                copy(base = todo.toIcs())
            }
        }

        open("Milch")
        waitFor("Category")
        // A sync brings a new quantity from another member of the household while the details are open.
        val synced = checkNotNull(VTodo.parse(checkNotNull(milch.base))).apply { quantity = "2 l" }
        check(runBlocking { app.taskStore.replace(milch, milch.copy(base = synced.toIcs(), baseEtag = "\"2\"")) })
        waitUntilRead("the synced quantity", { items(list).single() }) { it.quantity == "2 l" }
        closeDetails()

        assertHoldsFor("nothing written") {
            val stored = items(list).single()
            stored.state == TaskState.SYNCED && stored.quantity == "2 l" && stored.categories == listOf("Kasse", "Bio")
        }
        assertTrue("a sync was asked for", "afterLocalChange" !in app.sync.calls)
    }

    @Test
    fun nameCategoryAndQuantityAreStoredAsOneChange() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Milch", "Kühlregal")
        }

        open("Milch")
        composeRule.onNode(hasSetTextAction() and hasText("Milch")).performTextClearance()
        composeRule.onNode(hasSetTextAction() and hasText("Name", substring = true)).performTextInput("Hafermilch")
        // Tapping the chosen group clears the category.
        cell("Cold shelf").performClick()
        wheel().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        closeDetails()

        // The typed name shows before it is stored; wait for the stored item, then check that all three came in one
        // write (spec "Name, category and quantity at once").
        waitUntilRead("Hafermilch stored", { items(list).single() }) { it.summary == "Hafermilch" }
        val stored = items(list).single()
        assertEquals("Hafermilch", stored.summary)
        assertEquals(emptyList<String>(), stored.categories)
        assertEquals("2", stored.quantity)
        assertEquals(1L, runBlocking { app.taskStore.localChangeSeq() })
        waitForSyncCalls()
    }

    @Test
    fun savingAnItemThatBecameAConflictIsPointedOutAndKeepsTheName() {
        lateinit var milch: LocalTask
        start {
            list = chosen("einkauf", "Einkauf")
            milch = item(list, "Milch")
        }

        renameAfterAConflict(milch, "Milch", opened = "Quantity")

        waitFor("Milch not saved: it has a conflict to resolve.")
        assertKeptAfterTheRefusal(list, "Milch")
    }

    @Test
    fun deletingAnItemASyncRemovedShowsNoNotice() {
        lateinit var eier: LocalTask
        start {
            list = chosen("einkauf", "Einkauf")
            eier = item(list, "Eier")
        }

        open("Eier")
        composeRule.onNodeWithTag(DELETE_ITEM_TAG).performClick()
        waitFor("Eier deleted")
        // Another member deleted it, and a sync removed it while the undo time runs.
        runBlocking { app.taskStore.remove(eier) }
        waitUntilGone("Eier deleted")

        assertHoldsFor("no notice of a refused edit") { count(hasText("not saved", substring = true)) == 0 }
        assertEquals(emptyList<LocalTask>(), runBlocking { app.taskStore.tasks(list.localId) })
    }

    @Test
    fun deletingCanBeUndone() {
        start {
            list = chosen("einkauf", "Einkauf")
            item(list, "Brot")
        }

        open("Brot")
        composeRule.onNodeWithTag(DELETE_ITEM_TAG).performClick()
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
        composeRule.onNodeWithTag(DELETE_ITEM_TAG).performClick()
        waitUntilGone("Brot deleted")

        waitUntil("no item left", 10_000) { items(list).isEmpty() }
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
        assertEquals(0, count(hasTestTag(DELETE_ITEM_TAG)))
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

        // The conflict view closes only once the decision is stored; "Hafermilch" alone shows already before.
        waitUntilGone("Take the server's")
        waitFor("Hafermilch")
        waitUntilGone("Changed on two devices – tap to decide")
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
        // The conflict view closes only once the decision is stored; "Bio-Eier" alone shows already before.
        waitUntilGone("Keep mine")
        assertEquals(TaskState.CHANGED, items(list).single().state)
    }
}
