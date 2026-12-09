package io.github.tycho991.kombu.caldavclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Task 2.2 of household-chores: a due date moved by a tick gives way to the later one (design D7). */
class ChoreMergeTest {
    private val clock = Clock.fixed(Instant.parse("2027-05-06T09:00:00Z"), ZoneOffset.UTC)
    private val zone = ZoneOffset.UTC

    private fun chore(): VTodo = VTodo.new("chore-1", "Clean the sink", clock).apply {
        interval = "P1W"
        setDueDate(LocalDate.of(2027, 5, 8), zone)
    }

    private fun copy(todo: VTodo): VTodo = checkNotNull(VTodo.parse(todo.toIcs(), clock))

    private fun due(todo: VTodo, date: LocalDate): VTodo = copy(todo).apply { setDueDate(date, zone) }

    @Test
    fun theLaterDueDateWinsAfterATick() {
        val base = chore()
        val local = due(base, LocalDate.of(2027, 5, 12))
        val server = due(base, LocalDate.of(2027, 5, 13)).apply { summary = "Scrub the sink" }

        val merged = (VTodo.merge(base, local, server, laterDueWins = true) as MergeResult.Merged).task

        assertEquals(LocalDate.of(2027, 5, 13), merged.dueDate(zone))
        assertEquals("Scrub the sink", merged.summary)
    }

    @Test
    fun theLocalDueDateWinsWhenItIsLater() {
        val base = chore()
        val local = due(base, LocalDate.of(2027, 5, 14))
        val server = due(base, LocalDate.of(2027, 5, 13))

        val merged = (VTodo.merge(base, local, server, laterDueWins = true) as MergeResult.Merged).task

        assertEquals(LocalDate.of(2027, 5, 14), merged.dueDate(zone))
    }

    @Test
    fun aServerWithoutDueDateLosesToTheTick() {
        val base = chore()
        val local = due(base, LocalDate.of(2027, 5, 14))
        val server = due(base, LocalDate.of(2027, 5, 1)).apply { setDueDate(null, zone) }

        val merged = (VTodo.merge(base, local, server, laterDueWins = true) as MergeResult.Merged).task

        assertEquals(LocalDate.of(2027, 5, 14), merged.dueDate(zone))
    }

    @Test
    fun withoutATickDifferentDueDatesCollide() {
        val base = chore()
        val local = due(base, LocalDate.of(2027, 6, 1))
        val server = due(base, LocalDate.of(2027, 6, 3))

        assertEquals(MergeResult.Collision(setOf("DUE")), VTodo.merge(base, local, server))
    }

    @Test
    fun otherCollisionsStillCollideAfterATick() {
        val base = chore()
        val local = due(base, LocalDate.of(2027, 5, 12)).apply { summary = "Scrub the sink" }
        val server = due(base, LocalDate.of(2027, 5, 13)).apply { summary = "Wash the sink" }

        assertEquals(MergeResult.Collision(setOf("SUMMARY")), VTodo.merge(base, local, server, laterDueWins = true))
    }
}
