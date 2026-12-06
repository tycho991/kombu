package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.Effort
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Task 6.4 of household-chores: the fairness view and conflicts on chores (spec household-chores "Fairness view" and
 * "Conflicts on chores").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class FairnessAndConflictTest : HouseholdTestBase() {
    private val alex = DonePerson("alex", "Alex")
    private val sam = DonePerson("sam", "Sam")

    @Test
    fun theFairnessViewSharesTheEffortOfTheLast28Days() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            repeat(3) { done(list, "alex-$it", Effort.LIGHT, alex, daysAgo = it + 1L) }
            done(list, "sam-1", Effort.HEAVY, sam, daysAgo = 2)
            done(list, "sam-2", Effort.MEDIUM, sam, daysAgo = 27)
            // Older than 28 days: not counted.
            done(list, "sam-old", Effort.HEAVY, sam, daysAgo = 29)
        }
        openFairness()

        waitFor("Sam")
        assertTrue(shown("3 chores done"))
        assertTrue(shown("37.5%"))
        assertTrue(shown("2 chores done"))
        assertTrue(shown("62.5%"))
        assertFalse(shown("Other apps"))
    }

    @Test
    fun completionsFromOtherAppsAreShownTogether() {
        start(Area.HOUSEHOLD) {
            val list = choreList()
            done(list, "alex-1", Effort.MEDIUM, alex, daysAgo = 1)
            done(list, "other-1", Effort.MEDIUM, null, daysAgo = 1)
            done(list, "other-2", Effort.MEDIUM, null, daysAgo = 3)
        }
        openFairness()

        waitFor("Other apps")
        assertTrue(shown("2 chores done"))
        assertTrue(shown("66.7%"))
        assertTrue(shown("33.3%"))
    }

    @Test
    fun withoutCompletionsTheFairnessViewSaysSo() {
        start(Area.HOUSEHOLD) { choreList() }
        openFairness()

        waitFor("No chores were done in the last 28 days.")
    }

    @Test
    fun aChoreInConflictIsMarkedAndShowsBothVersionsWithChoreFields() {
        var sink = 0L
        start(Area.HOUSEHOLD) {
            val list = choreList()
            sink = syncedChore(list, "sink", "Clean the sink", "Kitchen", today)
            update(sink) {
                it.copy(
                    local = sinkIcs("Scrub the sink", "P1W", today),
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = sinkIcs("Wash the sink", "P2W", today.plusDays(1)),
                    serverEtag = "\"2\"",
                )
            }
        }
        click("Kitchen")
        waitFor("Conflict · ", substring = true)
        assertEquals(0, count(hasContentDescription("Mark “Scrub the sink” as done")))

        click("Scrub the sink")

        waitFor("Wash the sink")
        assertTrue(shown("every week"))
        assertTrue(shown("every 2 weeks"))
        assertTrue(shown("due Dec 3, 2026"))
        composeRule.onNodeWithText("Take the server's").performClick()
        waitUntil("the server's version is taken") { todo(sink)?.summary == "Wash the sink" }
        val stored = tasks().single()
        assertEquals(TaskState.SYNCED, stored.state)
        assertNull(stored.conflict)
    }

    private fun openFairness() {
        waitUntil("the fairness view is offered") { count(hasContentDescription("Who did what")) == 1 }
        composeRule.onNode(hasContentDescription("Who did what")).performClick()
    }

    /** A synced completion entry by [person], or from another app, [daysAgo] days before now. */
    private fun TestApp.done(list: LocalTaskList, uid: String, effort: Effort, person: DonePerson?, daysAgo: Long) {
        val at = Instant.ofEpochMilli(now).minus(Duration.ofDays(daysAgo))
        synced(
            list,
            uid,
            VTodo.new(uid, "Clean the sink", clock()).apply {
                complete(at)
                isCompletionEntry = true
                donePerson = person
                this.effort = effort.format()
                addRelation("sink", RelationType.SIBLING)
            },
        )
    }

    private fun TestApp.sinkIcs(name: String, interval: String, due: LocalDate): String =
        VTodo.new("sink", name, clock()).apply {
            categories = listOf("Kitchen")
            this.interval = interval
            effort = Effort.MEDIUM.format()
            setDueDate(due, ZoneOffset.UTC)
        }.toIcs()
}
