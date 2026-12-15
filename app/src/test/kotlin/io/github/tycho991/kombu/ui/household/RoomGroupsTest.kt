package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.chores.Urgency
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.TaskState
import org.junit.Assert.assertEquals
import org.junit.Test

/** Task 1.2 of room-tiles: the groups of a room (spec household-chores "Groups in a room"). */
class RoomGroupsTest {
    private var ids = 0L

    private fun chore(name: String, urgency: Double?, schedule: ChoreSchedule? = weekly) = Chore(
        localId = ++ids,
        listId = 1,
        name = name,
        room = "Kitchen",
        schedule = schedule,
        effort = Effort.MEDIUM,
        due = null,
        urgency = urgency?.let(::Urgency),
        completed = false,
        state = TaskState.SYNCED,
    )

    private fun List<ChoreGroup>.shown() = map { group -> group.kind to group.chores.map { it.name } }

    @Test
    fun theGroupsKeepTheOrderAndLeaveOutEmptyOnes() {
        val chores = listOf(
            chore("Overdue", 1.6),
            chore("Due", 1.3),
            chore("Soon", 0.8),
            chore("Fine", 0.2),
            chore("Clean the bin", null, ChoreSchedule.Anytime),
        )

        assertEquals(
            listOf(
                ChoreGroupKind.DUE to listOf("Overdue", "Due"),
                ChoreGroupKind.UPCOMING to listOf("Soon", "Fine"),
                ChoreGroupKind.ANYTIME to listOf("Clean the bin"),
            ),
            roomGroups(chores).shown(),
        )
    }

    @Test
    fun oneOffTasksComeLastAndARoomWithoutDueChoresHasNoDueGroup() {
        val chores = listOf(chore("Fine", 0.5), chore("Change the lamp", null, schedule = null))

        assertEquals(
            listOf(ChoreGroupKind.UPCOMING to listOf("Fine"), ChoreGroupKind.ONE_OFF to listOf("Change the lamp")),
            roomGroups(chores).shown(),
        )
    }

    @Test
    fun aRegularChoreWithoutUrgencyGoesToTheEndOfUpcoming() {
        val chores = listOf(chore("Without", null), chore("Overdue", 2.0), chore("Fine", 0.1))

        assertEquals(
            listOf(ChoreGroupKind.DUE to listOf("Overdue"), ChoreGroupKind.UPCOMING to listOf("Fine", "Without")),
            roomGroups(chores).shown(),
        )
    }

    @Test
    fun anEmptyRoomHasNoGroups() {
        assertEquals(emptyList<ChoreGroup>(), roomGroups(emptyList()))
    }

    private companion object {
        val weekly = ChoreSchedule.Every(ChoreInterval(1, IntervalUnit.WEEKS))
    }
}
