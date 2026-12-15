package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 6.2 of household-chores: the rooms, a room's chores, ticking off with undo, read-only and gone lists, and the
 * status light (spec household-chores "Rooms with progress", "Ticking off a chore", "A task without a room",
 * "Read-only and gone chore lists" and "Sync status of the household area").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class HouseholdRoomsTest : HouseholdTestBase() {
    private val tenDays = ChoreInterval(10, IntervalUnit.DAYS)
    private val light = hasContentDescription("Sync:", substring = true)

    @Test
    fun theRoomsShowTheirProgressAndDueChoresSortedByName() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            // Urgencies 0.5 and 1.0 in the kitchen, 0.25 in the bath.
            chore(list, "Wipe the hob", "Kitchen", today.plusDays(2), fourDays)
            chore(list, "Clean the sink", "Kitchen", today, fourDays)
            chore(list, "Clean the mirror", "Bath", today.plusDays(3), fourDays)
        }

        waitFor("Kitchen")
        assertTrue(shown("75 %"))
        assertTrue(shown("Nothing due"))
        assertTrue(shown("25 %"))
        assertTrue(shown("1 chore due"))
        assertTrue(top("Bath") < top("Kitchen"))
        assertTrue(top("75 %") < top("25 %"))
    }

    @Test
    fun aRoomShowsTheMostUrgentChoresFirstAndOneOffTasksAfterThem() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            // Urgencies 0.2, 1.3 and 0.8 with an interval of ten days.
            chore(list, "Descale the kettle", "Kitchen", today.plusDays(8), tenDays)
            chore(list, "Clean the oven", "Kitchen", today.minusDays(3), tenDays)
            chore(list, "Wipe the hob", "Kitchen", today.plusDays(2), tenDays)
            oneOff(list, "drawer", "Fix the drawer", "Kitchen")
        }
        click("Kitchen")

        waitFor("Fix the drawer")
        val order = listOf("Clean the oven", "Wipe the hob", "Descale the kettle", "Fix the drawer").map(::top)
        assertEquals(order.sorted(), order)
        assertTrue(shown("Due · ", substring = true))
        assertTrue(shown("Soon · ", substring = true))
        assertTrue(shown("Fine · ", substring = true))
        assertTrue(shown("One-off task"))
    }

    @Test
    fun tickingOffAChoreEmptiesItsBarAndSyncsWhenTheUndoOfferEnds() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")
        waitFor("Due · ", substring = true)

        tick("Clean the sink")

        waitFor("“Clean the sink” done")
        waitFor("Fine · ", substring = true)
        assertEquals(today.plusWeeks(1), todo(ids.single())?.dueDate(berlin))
        val completion = tasks().mapNotNull { it.shown?.let(VTodo::parse) }.single { it.isCompletionEntry }
        assertEquals("alex", completion.donePerson?.login)
        assertFalse("afterLocalChange" in app.sync.calls.toList())
        waitForGone("“Clean the sink” done")
        waitForSync()
    }

    @Test
    fun undoRestoresTheUrgencyAndUploadsNothing() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")
        tick("Clean the sink")
        waitFor("“Clean the sink” done")

        composeRule.onNodeWithText("Undo").performClick()

        waitForGone("“Clean the sink” done")
        waitFor("Due · ", substring = true)
        assertEquals(today, todo(ids.single())?.dueDate(berlin))
        assertEquals(listOf(TaskState.SYNCED), tasks().map { it.state })
        assertFalse("afterLocalChange" in app.sync.calls.toList())
    }

    @Test
    fun anUndoAfterTheTickWasUploadedSyncsItsRemoval() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")
        tick("Clean the sink")
        waitFor("“Clean the sink” done")
        // A sync uploads the tick within the undo time.
        tasks().forEach { task -> app.update(task.localId) { uploaded(it) } }

        composeRule.onNodeWithText("Undo").performClick()

        waitForGone("“Clean the sink” done")
        waitForSync()
        assertEquals(today, todo(ids.single())?.dueDate(berlin))
        assertEquals(setOf(TaskState.CHANGED, TaskState.DELETED), tasks().map { it.state }.toSet())
    }

    @Test
    fun leavingTheAreaDuringTheUndoOfferSyncsTheTick() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
        }
        click("Kitchen")
        tick("Clean the sink")
        waitFor("“Clean the sink” done")

        composeRule.onNode(hasContentDescription("Who did what")).performClick()

        waitForSync()
        waitFor("1 chore done")
        composeRule.onNode(hasContentDescription("Back")).performClick()
        waitFor("Clean the sink")
        assertFalse(shown("“Clean the sink” done"))
    }

    @Test
    fun tickingOffAOneOffTaskCompletesItAndRecordsTheCompletion() {
        var lamp = 0L
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Hoover the hall", "Hall", today)
            lamp = oneOff(list, "lamp", "Change the lamp", "Hall")
        }
        click("Hall")

        tick("Change the lamp")

        waitFor("“Change the lamp” done")
        waitUntil("the lamp left the room") { gone("Change the lamp") }
        assertNotNull(todo(lamp)?.completed)
        val completion = tasks().mapNotNull { it.shown?.let(VTodo::parse) }.single { it.isCompletionEntry }
        assertEquals("Change the lamp" to "alex", completion.summary to completion.donePerson?.login)
        assertTrue(shown("Hoover the hall"))
    }

    @Test
    fun theLastTaskLeavingARoomKeepsItsTitle() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
            oneOff(list, "lamp", "Change the lamp", "Hall")
        }
        click("Hall")

        tick("Change the lamp")

        waitUntil("the lamp left the room") { gone("Change the lamp") }
        assertTrue(shown("Hall"))
        assertFalse(shown("Without a room"))
    }

    @Test
    fun tasksWithoutARoomComeLastInTheirOwnRoom() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
            oneOff(list, "lamp", "Change the lamp", null)
        }

        waitFor("Without a room")
        assertTrue(top("Kitchen") < top("Without a room"))
        click("Without a room")
        waitFor("Change the lamp")
        assertTrue(shown("Without a room"))
        assertFalse(shown("Clean the sink"))
    }

    @Test
    fun aReadOnlyListShowsChoresWithUrgencyButNoWayToChangeThem() {
        start(Area.HOUSEHOLD) {
            val list = choreList(writable = false)
            syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
        }

        waitFor("You can only read this chore list.")
        assertEquals(0, count(hasSetTextAction()))
        click("Kitchen")
        waitFor("Due · ", substring = true)
        // Task 2.2 of room-tiles: no tile offers the action to tick off.
        assertEquals(0, count(hasAction("Mark “Clean the sink” as done")))
        assertEquals(0, count(hasContentDescription("Rename room")))
        composeRule.onNodeWithText("Clean the sink").performClick()
        assertFalse(shown("Edit chore"))
    }

    @Test
    fun aGoneListSaysSoAndOffersAnotherList() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
            runBlocking { taskStore.replaceList(list, list.copy(state = TaskListState.GONE)) }
        }

        waitFor("The chore list is no longer in your account.")
        assertEquals(0, count(hasSetTextAction()))
        assertTrue(shown("Kitchen"))
        click("Choose another list")
        waitFor("Chore list")
    }

    @Test
    fun offlineTheLightIsYellowAndTheSheetCountsTheTicks() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
            syncedChore(list, "hob", "Wipe the hob", "Kitchen", today)
        }
        click("Kitchen")
        tick("Clean the sink")
        tick("Wipe the hob")
        waitForGone("“Wipe the hob” done")
        runBlocking { app.taskStore.recordProblem(SyncProblem.Offline) }

        waitUntil("the light saying offline with two ticks") {
            description() == "Sync: Offline · 2 changes waiting. Show details."
        }
        composeRule.onNode(light).performClick()

        waitFor("The last sync failed: the server cannot be reached", substring = true)
        waitFor("2 changes are not uploaded yet.")
    }

    @Test
    fun pullingTheRoomsDownSyncs() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
        }
        waitFor("Kitchen")

        composeRule.onNodeWithText("Kitchen").performTouchInput { swipeDown(startY = centerY, endY = centerY + PULL) }

        waitUntil("a sync asked for") { "syncNow" in app.sync.calls.toList() }
    }

    /** [task] as a sync leaves it after uploading it. */
    private fun uploaded(task: LocalTask): LocalTask = task.copy(
        base = task.shown,
        baseEtag = "\"2\"",
        local = null,
        state = TaskState.SYNCED,
        dueFromTick = false,
    )

    /** The top of the first node with [text], in pixels. */
    private fun top(text: String): Float {
        waitFor(text)
        return composeRule.onAllNodes(hasText(text))[0].fetchSemanticsNode().boundsInRoot.top
    }

    /** What the light tells a screen reader. */
    private fun description(): String? = composeRule.onAllNodes(light).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private companion object {
        /** Distance of a pull, further than the refresh threshold, in pixels. */
        const val PULL = 900f
    }
}
