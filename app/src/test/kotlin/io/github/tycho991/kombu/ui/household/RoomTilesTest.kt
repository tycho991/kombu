package io.github.tycho991.kombu.ui.household

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.chores.Urgency
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 1.1, 2.1, 2.2, 3.1 and 5.2 of room-tiles: a room's tiles with their line and fill, the groups, the swipe and
 * the hint (spec household-chores "Due date relative to today", "Groups in a room", "Swiping a chore to tick it off",
 * "Ticking off without a swipe" and "Swipe hint").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class RoomTilesTest : HouseholdTestBase() {
    private val tenDays = ChoreInterval(10, IntervalUnit.DAYS)
    private val fourteenDays = ChoreInterval(14, IntervalUnit.DAYS)
    private val hint = "Swipe right to tick off a chore"
    private val seenKey = booleanPreferencesKey("swipe_hint_seen")

    private fun TestApp.anytime(list: LocalTaskList, uid: String, name: String, room: String) = synced(
        list,
        uid,
        VTodo.new(uid, name, clock()).apply {
            categories = listOf(room)
            isAnytime = true
        },
    )

    /** The tile of the chore [name]. */
    private fun tile(name: String): SemanticsNodeInteraction {
        waitFor(name)
        return composeRule.onNode(hasText(name))
    }

    /** How full the tile of [name] is, or `null` when it has no fill. */
    private fun fill(name: String): Float? {
        composeRule.waitForIdle()
        return tile(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current
    }

    private fun top(text: String): Float = composeRule.onNode(hasText(text)).fetchSemanticsNode().boundsInRoot.top

    private fun topOf(matcher: SemanticsMatcher): Float =
        composeRule.onNode(matcher).fetchSemanticsNode().boundsInRoot.top

    // Line (task 1.1)

    @Test
    fun theLineGivesTheLevelAndTheDueDateRelativeToToday() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Wash the mats", "Bath", today.minusDays(347), fourteenDays)
            chore(list, "Clean the sink", "Bath", today.plusDays(3))
            chore(list, "Clean the bath", "Bath", today.minusDays(4))
            chore(list, "Clean the toilet", "Bath", today)
            chore(list, "Wipe the mirror", "Bath", today.plusDays(1))
            chore(list, "Wipe the tiles", "Bath", today.minusDays(1))
        }
        click("Bath")

        waitFor("Overdue · 347 days ago · every 14 days")
        assertTrue(shown("Fine · in 3 days · every week"))
        assertTrue(shown("Overdue · 4 days ago · every week"))
        assertTrue(shown("Due · due today · every week"))
        assertTrue(shown("Soon · due tomorrow · every week"))
        assertTrue(shown("Due · 1 day ago · every week"))
    }

    @Test
    @Config(qualifiers = PlanTestBase.SCREEN_DE)
    fun theLineInGerman() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Badematten waschen", "Bad", today.minusDays(347), fourteenDays)
            chore(list, "Waschbecken putzen", "Bad", today.plusDays(6), tenDays)
        }
        click("Bad")

        waitFor("Überfällig · seit 347 Tagen · alle 14 Tage")
        assertTrue(shown("Gut · in 6 Tagen · alle 10 Tage"))
        assertEquals(1, count(hasContentDescription("Fällig, 1 Aufgabe")))
        assertEquals(1, count(hasContentDescription("Demnächst")))
    }

    // Groups and fill (task 2.1)

    @Test
    fun theChoresStandUnderTheirGroupHeadings() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            // Urgencies 0.2, 1.3, 1.6 and 0.8 with an interval of ten days.
            chore(list, "Descale the kettle", "Kitchen", today.plusDays(8), tenDays)
            chore(list, "Clean the oven", "Kitchen", today.minusDays(3), tenDays)
            chore(list, "Defrost the freezer", "Kitchen", today.minusDays(6), tenDays)
            chore(list, "Wipe the hob", "Kitchen", today.plusDays(2), tenDays)
            anytime(list, "bin", "Clean the bin", "Kitchen")
        }
        click("Kitchen")

        waitFor("Clean the bin")
        val due = hasContentDescription("Due, 2 chores")
        val upcoming = hasContentDescription("Upcoming")
        val anytime = hasContentDescription("Anytime")
        assertEquals(1, count(due))
        assertEquals(0, count(hasContentDescription("One-off")))
        val order = listOf(
            topOf(due),
            top("Defrost the freezer"),
            top("Clean the oven"),
            topOf(upcoming),
            top("Wipe the hob"),
            top("Descale the kettle"),
            topOf(anytime),
            top("Clean the bin"),
        )
        assertEquals(order.sorted(), order)
    }

    @Test
    fun aTileFillsWithItsUrgencyAndEmptiesWhenTickedOff() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the oven", "Kitchen", today.minusDays(6), tenDays)
            chore(list, "Wipe the hob", "Kitchen", today.plusDays(2), tenDays)
            anytime(list, "bin", "Clean the bin", "Kitchen")
            oneOff(list, "drawer", "Fix the drawer", "Kitchen")
        }
        click("Kitchen")

        waitFor("Fix the drawer")
        assertEquals(1f, fill("Clean the oven"))
        assertEquals(0.8f, fill("Wipe the hob")!!, 0.001f)
        assertEquals(null, fill("Clean the bin"))
        assertEquals(null, fill("Fix the drawer"))

        tick("Clean the oven")

        waitFor("Fine · in 10 days · every 10 days")
        assertEquals(0f, fill("Clean the oven"))
        assertEquals(1, count(hasContentDescription("Upcoming")))
        assertEquals(0, count(hasContentDescription("Due, ", substring = true)))
    }

    // Swipe (task 3.1)

    @Test
    fun aSwipeToTheRightPastTheThresholdTicksOff() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")

        tile("Clean the sink").performTouchInput { swipeRight() }

        waitFor("“Clean the sink” done")
        waitFor("Fine · in 7 days · every week")
        assertEquals(today.plusWeeks(1), todo(ids.single())?.dueDate(berlin))
    }

    @Test
    fun pastTheThresholdTheRevealedAreaSaysThatLettingGoMarksItDone() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
        }
        click("Kitchen")
        val tile = tile("Clean the sink")

        tile.performTouchInput {
            down(Offset(left + 20f, centerY))
            repeat(STEPS) { moveBy(Offset(width * 0.15f / STEPS, 0f)) }
        }
        assertTrue(shown("Done"))
        assertFalse(shown("Release: done"))
        tile.performTouchInput { repeat(STEPS) { moveBy(Offset(width * 0.5f / STEPS, 0f)) } }
        assertTrue(shown("Release: done"))
        tile.performTouchInput { up() }

        waitFor("“Clean the sink” done")
    }

    @Test
    fun aShortSwipeAndASwipeToTheLeftTickNothing() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")

        tile("Clean the sink").performTouchInput {
            swipeRight(startX = left + 20f, endX = left + 20f + width * 0.2f, durationMillis = SLOW)
        }
        tile("Clean the sink").performTouchInput { swipeLeft() }

        composeRule.waitForIdle()
        assertFalse(shown("“Clean the sink” done"))
        assertTrue(shown("Due · due today · every week"))
        assertEquals(today, todo(ids.single())?.dueDate(berlin))
        assertEquals(1, tasks().size)
    }

    /** Review finding: a slow swipe let go just past the threshold ticks off; the tick and the settle agree. */
    @Test
    fun aSlowSwipeLetGoPastTheThresholdTicksOff() {
        var sink = 0L
        start(Area.HOUSEHOLD) {
            val list = choreList()
            sink = chore(list, "Clean the sink", "Kitchen", today)
        }
        click("Kitchen")

        tile("Clean the sink").performTouchInput {
            swipeRight(startX = left + 20f, endX = left + 20f + width * 0.5f, durationMillis = SLOW)
        }

        waitFor("“Clean the sink” done")
        waitFor("Fine · in 7 days · every week")
        assertEquals(today.plusWeeks(1), todo(sink)?.dueDate(berlin))
    }

    /** Review finding: a fast flick that ends before the threshold must not tick off by its speed alone. */
    @Test
    fun aFastShortFlickTicksNothing() {
        lateinit var ids: List<Long>
        start(Area.HOUSEHOLD) {
            val list = choreList()
            ids = listOf(syncedChore(list, "sink", "Clean the sink", "Kitchen", today))
        }
        click("Kitchen")

        tile("Clean the sink").performTouchInput {
            swipeRight(startX = left + 20f, endX = left + 20f + width * 0.2f, durationMillis = FAST)
        }

        composeRule.waitForIdle()
        assertFalse(shown("“Clean the sink” done"))
        assertTrue(shown("Due · due today · every week"))
        assertEquals(today, todo(ids.single())?.dueDate(berlin))
    }

    /** Review finding: a tap on a tile that slides back catches it instead of opening the sheet. */
    @Test
    fun aTapOnATileSlidingBackCatchesItAndOpensNothing() {
        start(Area.HOUSEHOLD) { chore(choreList(), "Clean the sink", "Kitchen", today) }
        click("Kitchen")
        val tile = tile("Clean the sink")
        composeRule.mainClock.autoAdvance = false

        tile.performTouchInput {
            swipeRight(startX = left + 20f, endX = left + 20f + width * 0.3f, durationMillis = SLOW)
        }
        composeRule.mainClock.advanceTimeBy(FRAME)
        tile.performTouchInput { click(center) }
        composeRule.mainClock.autoAdvance = true

        composeRule.waitForIdle()
        assertFalse(shown("Edit chore"))
        assertFalse(shown("“Clean the sink” done"))
        // The tile is back at rest: no green area shows.
        assertFalse(shown("Done"))
    }

    @Test
    fun aChoreInConflictCannotBeSwipedNorTickedOff() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            val id = syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
            update(id) { it.copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED, server = it.base) }
        }
        click("Kitchen")
        waitFor("Conflict · ", substring = true)

        tile("Clean the sink").performTouchInput { swipeRight() }

        composeRule.waitForIdle()
        assertFalse(shown("“Clean the sink” done"))
        assertEquals(0, count(hasAction("Mark “Clean the sink” as done")))
        assertEquals(1, tasks().size)
    }

    @Test
    fun aReadOnlyListCannotBeSwipedAndShowsNoHint() {
        start(Area.HOUSEHOLD) {
            val list = choreList(writable = false)
            syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
        }
        click("Kitchen")
        waitFor("Due · ", substring = true)

        tile("Clean the sink").performTouchInput { swipeRight() }

        composeRule.waitForIdle()
        assertFalse(shown("“Clean the sink” done"))
        assertEquals(0, count(hasAction("Mark “Clean the sink” as done")))
        assertFalse(shown(hint))
        assertEquals(1, tasks().size)
    }

    // Hint (task 5.2)

    @Test
    fun theHintShowsUntilOkAndStaysGone() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
            chore(list, "Clean the mirror", "Bath", today)
        }
        click("Kitchen")

        waitFor(hint)
        assertTrue(top(hint) < top("Clean the sink"))
        click("OK")

        waitForGone(hint)
        waitUntil("the dismissal is stored") { runBlocking { app.householdStore.data.first()[seenKey] == true } }
        pressBack()
        click("Bath")
        waitFor("Clean the mirror")
        assertFalse(shown(hint))
    }

    /** A room with the due chore `Clean the sink` composed alone, in a right-to-left layout. */
    private fun rightToLeftRoom(onTick: (Chore) -> Unit = {}) {
        val chore = Chore(
            localId = 1,
            listId = 1,
            name = "Clean the sink",
            room = "Kitchen",
            schedule = ChoreSchedule.Every(weekly),
            effort = Effort.MEDIUM,
            due = today,
            urgency = Urgency(1.0),
            completed = false,
            state = TaskState.SYNCED,
        )
        val state = HouseholdUiState(
            loading = false,
            list = LocalTaskList(href = "/haushalt/", name = "Haushalt", color = null, writable = true),
            today = today,
            swipeHint = true,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                RoomChores(state, listOf(chore), onTick = onTick, onOpen = {})
            }
        }
    }

    /** Review finding: in a right-to-left layout the swipe goes to the left, and the hint says so. */
    @Test
    fun inARightToLeftLayoutTheHintSaysLeft() {
        rightToLeftRoom()

        waitFor("Swipe left to tick off a chore")
        assertFalse(shown(hint))
    }

    /** In a right-to-left layout a swipe to the left ticks off, one to the right does nothing. */
    @Test
    fun inARightToLeftLayoutASwipeToTheLeftTicksOff() {
        val ticked = mutableListOf<String>()
        rightToLeftRoom { ticked += it.name }

        tile("Clean the sink").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), ticked)

        tile("Clean the sink").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf("Clean the sink"), ticked)
    }

    @Test
    fun aHintDismissedBeforeAStartIsNotShown() {
        start(Area.HOUSEHOLD) {
            runBlocking { householdStore.edit { it[seenKey] = true } }
            val list = choreList()
            chore(list, "Clean the sink", "Kitchen", today)
        }
        click("Kitchen")

        waitFor("Clean the sink")
        assertFalse(shown(hint))
    }

    private companion object {
        const val STEPS = 10
        const val SLOW = 2_000L
        const val FAST = 50L
        const val FRAME = 16L
    }
}
