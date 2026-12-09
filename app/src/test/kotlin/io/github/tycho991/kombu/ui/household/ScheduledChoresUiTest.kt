package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Tasks 5.1 and 5.2 of fixed-month-and-anytime-chores: the plan choice of the chore sheet and the rows of chores on
 * fixed months and anytime chores (spec household-chores "Adding a chore", "Editing and deleting a chore", "Rooms with
 * progress" and "Last done of an anytime chore", design D8 and D9).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class ScheduledChoresUiTest : HouseholdTestBase() {
    private val april = LocalDate.of(2027, 4, 1)

    private fun TestApp.inMonths(list: LocalTaskList, uid: String, name: String, room: String, due: LocalDate) = synced(
        list,
        uid,
        VTodo.new(uid, name, clock()).apply {
            categories = listOf(room)
            months = "4,10"
            interval = "P6M"
            setDueDate(due, ZoneOffset.UTC)
        },
    )

    private fun TestApp.anytime(list: LocalTaskList, uid: String, name: String, room: String) = synced(
        list,
        uid,
        VTodo.new(uid, name, clock()).apply {
            categories = listOf(room)
            isAnytime = true
        },
    )

    private fun TestApp.doneOn(list: LocalTaskList, chore: String, at: Instant) = synced(
        list,
        "$chore-done",
        VTodo.new("$chore-done", "done", clock()).apply {
            complete(at)
            addRelation(chore, RelationType.SIBLING)
            isCompletionEntry = true
        },
    )

    private fun newChore(name: String) {
        waitFor("Choose rooms")
        composeRule.onNode(hasSetTextAction()).performTextInput(name)
        composeRule.onNode(hasContentDescription("Add chore")).performClick()
        waitFor("New chore")
    }

    private fun save() = composeRule.onNode(hasText("Save") and hasClickAction())

    private fun added(): VTodo = tasks().mapNotNull { it.shown?.let(VTodo::parse) }.single()

    // The chore sheet

    @Test
    fun monthsWithoutAChoiceDoNotSaveAndTwiceAYearIsDueOnTheFirstOfApril() {
        start(Area.HOUSEHOLD) { choreList() }
        newChore("Swap jackets and shoes")

        click("In months")

        waitFor("Choose at least one month.")
        save().assertIsNotEnabled()
        click("Apr")
        click("Oct")
        waitForGone("Choose at least one month.")
        waitFor("Next: due Apr 1, 2027")
        save().assertIsEnabled()
        click("Save")

        waitFor("Without a room")
        val chore = added()
        assertEquals("4,10", chore.months)
        assertEquals("P6M", chore.interval)
        assertEquals(april, chore.dueDate(berlin))
    }

    @Test
    fun anAnytimeChoreHasNoDueDateAndShowsWhenItWasLastDone() {
        start(Area.HOUSEHOLD) { choreList() }
        newChore("Clean the bin")

        click("Anytime")

        waitForGone("Due today")
        assertTrue(gone("Pick a date"))
        assertFalse(shown("Next:", substring = true))
        click("Save")
        click("Without a room")
        waitFor("Anytime · never done")
        val chore = added()
        assertTrue(chore.isAnytime)
        assertNull(chore.dueDate(berlin))
        assertNull(chore.interval)

        tick("Clean the bin")

        waitFor("Anytime · last done today")
        composeRule.onNode(hasText("Undo")).performClick()
        waitFor("Anytime · never done")
    }

    @Test
    fun aChoreOnFixedMonthsKeepsItsDueDateWhileItsMonthsStay() {
        var swap = 0L
        start(Area.HOUSEHOLD) { swap = inMonths(choreList(), "swap", "Swap jackets", "Hall", april.plusDays(14)) }
        click("Hall")
        click("Swap jackets")
        waitFor("Edit chore")

        composeRule.onNode(hasText("In months") and isSelected()).assertExists()
        composeRule.onNode(hasText("Apr")).assertIsSelected()
        waitFor("Next: due Apr 15, 2027")
        click("Heavy")
        click("Save")

        waitUntil("the effort is saved") { todo(swap)?.effort == "3" }
        assertEquals(april.plusDays(14), todo(swap)?.dueDate(berlin))
        click("Swap jackets")
        waitFor("Edit chore")
        click("Mar")
        waitFor("Next: due Mar 1, 2027")
    }

    @Test
    fun aSuggestionFromTheCatalogStartsWithAnInterval() {
        start(Area.HOUSEHOLD) { choreList() }
        waitFor("Choose rooms")
        composeRule.onNode(hasSetTextAction()).performTextInput("hob")
        click("Wipe the hob")
        waitFor("New chore")

        composeRule.onNode(hasText("Interval")).assertIsSelected()
        assertEquals(1, count(hasSetTextAction() and hasText("3")))
    }

    @Test
    @Config(qualifiers = PlanTestBase.SCREEN_DE)
    fun theMonthChipsAndRowsSpeakGerman() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            inMonths(list, "swap", "Jacken tauschen", "Flur", april)
            anytime(list, "bin", "Mülleimer putzen", "Flur")
            doneOn(list, "bin", Instant.parse("2026-11-20T09:00:00Z"))
        }
        click("Flur")

        waitFor("im April und Oktober", substring = true)
        waitFor("Jederzeit · zuletzt am 20.11.2026")
        click("Mülleimer putzen")
        waitFor("Aufgabe bearbeiten")
        click("In Monaten")
        listOf("Jan", "Mär", "Mai", "Okt", "Dez").forEach { waitFor(it) }
    }

    @Test
    fun aConflictShowsHowEachVersionIsPlanned() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            val swap = inMonths(list, "swap", "Swap jackets", "Hall", april)
            update(swap) {
                val anytime = VTodo.new("swap", "Swap the jackets", clock()).apply {
                    categories = listOf("Hall")
                    isAnytime = true
                }
                it.copy(
                    local = anytime.toIcs(),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = it.base,
                    serverEtag = "\"2\"",
                )
            }
        }
        click("Hall")
        click("Swap the jackets")

        waitFor("in April and October")
        assertTrue(shown("Anytime"))
        assertTrue(shown("due Apr 1, 2027"))
        // Only the version on fixed months has a due date.
        assertEquals(1, count(hasText("due", substring = true)))
    }

    // Rows in a room

    @Test
    fun aRoomShowsBothKindsInOrder() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the oven", "Kitchen", today.minusDays(3))
            inMonths(list, "swap", "Swap jackets", "Kitchen", april)
            anytime(list, "bin", "Clean the bin", "Kitchen")
            anytime(list, "larder", "Air the larder", "Kitchen")
            oneOff(list, "drawer", "Fix the drawer", "Kitchen")
            doneOn(list, "bin", Instant.parse("2026-11-20T09:00:00Z"))
        }
        waitFor("1 chore due")
        click("Kitchen")

        waitFor("Fix the drawer")
        val order = listOf("Clean the oven", "Swap jackets", "Air the larder", "Clean the bin", "Fix the drawer")
        val tops = order.map { composeRule.onNode(hasText(it)).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        // 62 days since 1 October of 182 until 1 April: fine.
        assertTrue(shown("Fine · due Apr 1, 2027 · in April and October"))
        assertTrue(shown("Anytime · last done Nov 20, 2026"))
        assertTrue(shown("Anytime · never done"))
    }
}
