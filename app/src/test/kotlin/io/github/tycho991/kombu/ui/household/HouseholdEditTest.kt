package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 6.3 of household-chores: the field with catalog suggestions, the chore sheet, renaming a room, starting from the
 * catalog and refused edits (spec household-chores "Adding a chore", "Editing and deleting a chore", "Renaming a
 * room", "Starting from the catalog" and "Refused chore edits are pointed out").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class HouseholdEditTest : HouseholdTestBase() {
    @Test
    fun aSuggestionOpensTheSheetWithTheCatalogChoreAndSavingAddsIt() {
        start(Area.HOUSEHOLD) { choreList() }
        waitFor("Choose rooms")

        composeRule.onNode(hasSetTextAction()).performTextInput("hob")
        click("Wipe the hob")

        waitFor("New chore")
        assertEquals(1, count(hasSetTextAction() and hasText("Kitchen")))
        assertEquals(1, count(hasSetTextAction() and hasText("3")))
        click("Save")
        waitFor("Kitchen")
        val added = visible().single()
        assertEquals(
            listOf("Wipe the hob", "Kitchen", "P3D", "1"),
            listOf(added.summary, added.categories.first(), added.interval, added.effort),
        )
        assertEquals(today.plusDays(3), added.dueDate(berlin))
        composeRule.onNode(hasSetTextAction()).performTextInput("Wipe")
        waitFor("Wipe the worktops")
        // The rooms list shows no chore names, so only a suggestion could show it.
        assertFalse(shown("Wipe the hob"))
    }

    @Test
    fun aChoreSetAsDueTodayIsDue() {
        start(Area.HOUSEHOLD) { choreList() }
        waitFor("Choose rooms")
        composeRule.onNode(hasSetTextAction()).performTextInput("Water the plants")
        composeRule.onNode(hasContentDescription("Add chore")).performClick()
        waitFor("New chore")

        click("Due today")
        waitFor("Next: due today")
        click("Save")

        click("Without a room")
        waitFor("Due · due today · every week")
        assertEquals(today, visible().single().dueDate(berlin))
    }

    @Test
    fun aLongerIntervalMovesTheDueDateFromTheDayLastDone() {
        var sink = 0L
        start(Area.HOUSEHOLD) {
            sink = chore(choreList(), "Clean the sink", "Kitchen", today.plusWeeks(1))
        }
        click("Kitchen")
        click("Clean the sink")
        waitFor("Edit chore")

        composeRule.onNode(hasSetTextAction() and hasText("1")).performTextReplacement("2")
        click("Save")

        waitFor("every 2 weeks", substring = true)
        assertEquals(today.plusWeeks(2), todo(sink)?.dueDate(berlin))
    }

    /** Task 4.1 of room-tiles: "Done" in the sheet (spec "Ticking off without a swipe", scenario "From the sheet"). */
    @Test
    fun doneInTheSheetTicksTheChoreOffAndClosesTheSheet() {
        var sink = 0L
        start(Area.HOUSEHOLD) { sink = chore(choreList(), "Clean the sink", "Kitchen", today) }
        click("Kitchen")
        click("Clean the sink")
        waitFor("Edit chore")

        composeRule.onNode(hasText("Done") and hasClickAction()).assertIsEnabled().performClick()

        waitFor("“Clean the sink” done")
        assertFalse(shown("Edit chore"))
        waitFor("Fine · in 7 days · every week")
        assertEquals(today.plusWeeks(1), todo(sink)?.dueDate(berlin))
    }

    /** Task 4.1 of room-tiles: "Done" waits until a change is saved, so that it never drops an edit (R2). */
    @Test
    fun doneIsDisabledAfterAFieldChanged() {
        start(Area.HOUSEHOLD) { chore(choreList(), "Clean the sink", "Kitchen", today) }
        click("Kitchen")
        click("Clean the sink")
        waitFor("Edit chore")

        composeRule.onNode(hasSetTextAction() and hasText("Clean the sink")).performTextReplacement("Scrub the sink")

        composeRule.onNode(hasText("Done") and hasClickAction()).assertIsNotEnabled()
    }

    /** Task 4.1 of room-tiles: a new chore cannot be ticked off before it exists. */
    @Test
    fun theSheetOfANewChoreHasNoDone() {
        start(Area.HOUSEHOLD) { choreList() }
        waitFor("Choose rooms")
        composeRule.onNode(hasSetTextAction()).performTextInput("Water the plants")
        composeRule.onNode(hasContentDescription("Add chore")).performClick()
        waitFor("New chore")
        assertEquals(0, count(hasText("Done") and hasClickAction()))
    }

    @Test
    fun deletingAChoreKeepsItsCompletionsForTheFairnessView() {
        start(Area.HOUSEHOLD) {
            val sink = chore(choreList(), "Clean the sink", "Kitchen", today)
            runBlocking {
                repeat(2) { chores.tick(sink, DonePerson("alex", "Alex")) }
            }
        }
        click("Kitchen")
        click("Clean the sink")
        waitFor("Edit chore")

        click("Delete")

        waitUntil("the chore is gone") { gone("Clean the sink") }
        assertEquals(2, tasks().count { it.shown?.let(VTodo::parse)?.isCompletionEntry == true })
        composeRule.onNode(hasContentDescription("Who did what")).performClick()
        waitFor("2 chores done")
        assertTrue(shown("Alex"))
    }

    @Test
    fun renamingARoomMovesAllItsChoresAndSyncs() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            syncedChore(list, "mirror", "Clean the mirror", "Bath", today)
            syncedChore(list, "toilet", "Clean the toilet", "Bath", today)
            oneOff(list, "lamp", "Change the lamp", "Bath")
        }
        click("Bath")
        composeRule.onNode(hasContentDescription("Rename room")).performClick()

        composeRule.onNode(hasSetTextAction() and hasText("Bath")).performTextReplacement("Bathroom")
        composeRule.onNodeWithText("Rename").performClick()

        waitFor("Bathroom")
        waitUntil("all three are in the bathroom") {
            visible().map { it.categories.firstOrNull() } == listOf("Bathroom", "Bathroom", "Bathroom")
        }
        assertEquals(listOf(TaskState.CHANGED, TaskState.CHANGED, TaskState.CHANGED), tasks().map { it.state })
        // The room shows its tasks once the renamed rows reach the screen, which may be after the database has them.
        waitFor("Change the lamp")
        waitForSync()
    }

    @Test
    fun anEmptyListStartsFromTheChosenCatalogRooms() {
        start(Area.HOUSEHOLD) { choreList() }
        click("Choose rooms")
        waitFor("Start with these rooms")

        click("Kitchen")
        click("Bathroom")
        click("Add chores")

        waitUntil("the chores of both rooms are added") { visible().size == KITCHEN_AND_BATHROOM }
        val sink = visible().single { it.summary == "Clean the sink" }
        assertEquals("P1W" to today.plusDays(4), sink.interval to sink.dueDate(berlin))
        waitFor("Bathroom")
        assertTrue(shown("Kitchen"))
        assertFalse(shown("Choose rooms"))
    }

    @Test
    fun savingAChoreDeletedElsewhereIsPointedOut() {
        var sink = 0L
        start(Area.HOUSEHOLD) {
            val list = choreList()
            sink = syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
            chore(list, "Wipe the hob", "Kitchen", today)
        }
        click("Kitchen")
        click("Clean the sink")
        waitFor("Edit chore")
        runBlocking { app.taskStore.remove(checkNotNull(app.tasks.task(sink))) }

        composeRule.onNode(hasSetTextAction() and hasText("1")).performTextReplacement("2")
        click("Save")

        waitFor("“Clean the sink” was not saved because it no longer exists.")
        assertEquals(listOf("Wipe the hob"), visible().map { it.summary })
    }

    /** The chores and one-off tasks of the chore list, without completion entries. */
    private fun visible(): List<VTodo> = tasks()
        .filter { it.state != TaskState.DELETED }
        .mapNotNull { it.shown?.let(VTodo::parse) }
        .filter { !it.isCompletionEntry }

    private companion object {
        /** The chores of the rooms Kitchen and Bathroom in the English catalog. */
        const val KITCHEN_AND_BATHROOM = 15
    }
}
