package io.github.tycho991.kombu.caldavclient

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Task 2.1 of household-chores: due dates, relations and the chore and completion properties of a task (spec
 * caldav-tasks "Task due date", "Task relations", "Chore and completion properties" and "Tasks keep what Kombu does
 * not use").
 */
class VTodoChoresTest {
    private val clock = Clock.fixed(Instant.parse("2027-03-01T10:00:00Z"), ZoneOffset.UTC)
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun lines(todo: VTodo): List<String> =
        todo.toIcs().replace("\r\n ", "").split("\r\n").filter { it.isNotEmpty() }

    private fun again(todo: VTodo): VTodo = checkNotNull(VTodo.parse(todo.toIcs(), clock))

    private fun task(vararg properties: String): VTodo = checkNotNull(
        VTodo.parse(
            (
                listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Other//App//EN", "BEGIN:VTODO", "UID:chore-1") +
                    properties + listOf("END:VTODO", "END:VCALENDAR", "")
                ).joinToString("\r\n"),
            clock,
        ),
    )

    @Test
    fun allDayDueDate() {
        val todo = VTodo.new("chore-1", "Hoover the hall", clock)
        todo.setDueDate(LocalDate.of(2027, 3, 10), berlin)
        assertTrue("DUE;VALUE=DATE:20270310" in lines(todo), lines(todo).toString())
        assertEquals(LocalDate.of(2027, 3, 10), again(todo).dueDate(berlin))
    }

    @Test
    fun dueDateWithTimeIsReadAsItsDayInTheZone() {
        assertEquals(LocalDate.of(2027, 3, 10), task("DUE:20270310T180000Z").dueDate(berlin))
        assertEquals(LocalDate.of(2027, 3, 11), task("DUE:20270310T233000Z").dueDate(berlin))
        assertEquals(LocalDate.of(2027, 3, 11), task("DUE;TZID=Europe/Berlin:20270311T003000").dueDate(berlin))
        assertEquals(LocalDate.of(2027, 3, 10), task("DUE:20270310T233000").dueDate(berlin))
    }

    @Test
    fun noDueDate() {
        assertNull(task("SUMMARY:Lamp").dueDate(berlin))
    }

    @Test
    fun clearingTheDueDateRemovesIt() {
        val todo = task("DUE;VALUE=DATE:20270310")
        todo.setDueDate(null, berlin)
        assertFalse(lines(todo).any { it.startsWith("DUE") })
    }

    @Test
    fun startAfterTheNewDueDateIsRemoved() {
        val todo = task("DTSTART;VALUE=DATE:20270401", "DUE;VALUE=DATE:20270410")
        todo.setDueDate(LocalDate.of(2027, 3, 10), berlin)
        assertFalse(lines(todo).any { it.startsWith("DTSTART") })
        assertEquals(LocalDate.of(2027, 3, 10), todo.dueDate(berlin))
    }

    @Test
    fun startOnTheNewDueDateIsRemovedAndAnEarlierOneKept() {
        val same = task("DTSTART:20270310T080000Z")
        same.setDueDate(LocalDate.of(2027, 3, 10), berlin)
        assertFalse(lines(same).any { it.startsWith("DTSTART") })

        val earlier = task("DTSTART;VALUE=DATE:20270301")
        earlier.setDueDate(LocalDate.of(2027, 3, 10), berlin)
        assertTrue("DTSTART;VALUE=DATE:20270301" in lines(earlier))
    }

    @Test
    fun siblingRelation() {
        val todo = VTodo.new("done-1", "Hoover the hall", clock)
        todo.addRelation("chore-1", RelationType.SIBLING)
        assertTrue("RELATED-TO;RELTYPE=SIBLING:chore-1" in lines(todo), lines(todo).toString())
        assertEquals(listOf(TaskRelation("chore-1", RelationType.SIBLING)), again(todo).relations)
    }

    @Test
    fun relationTypesAreRead() {
        val todo = task(
            "RELATED-TO:parent-1",
            "RELATED-TO;RELTYPE=CHILD:child-1",
            "RELATED-TO;RELTYPE=parent:parent-2",
            "RELATED-TO;RELTYPE=X-OTHER:other-1",
        )
        assertEquals(
            listOf(
                TaskRelation("parent-1", RelationType.PARENT),
                TaskRelation("child-1", RelationType.CHILD),
                TaskRelation("parent-2", RelationType.PARENT),
                TaskRelation("other-1", RelationType.OTHER),
            ),
            todo.relations,
        )
    }

    @Test
    fun parentAndChildRelationsCanBeAddedButNoOtherType() {
        val todo = VTodo.new("t", "T", clock)
        todo.addRelation("p", RelationType.PARENT)
        todo.addRelation("c", RelationType.CHILD)
        assertEquals(listOf(RelationType.PARENT, RelationType.CHILD), again(todo).relations.map { it.type })
        assertThrows<IllegalArgumentException> { todo.addRelation("o", RelationType.OTHER) }
    }

    @Test
    fun personOfACompletion() {
        val todo = VTodo.new("done-1", "Hoover the hall", clock)
        todo.donePerson = DonePerson("alex", "Alex")
        todo.isCompletionEntry = true
        assertTrue("X-KOMBU-DONE-BY;CN=Alex:alex" in lines(todo), lines(todo).toString())
        assertTrue("X-KOMBU-DONE:1" in lines(todo))
        val read = again(todo)
        assertEquals(DonePerson("alex", "Alex"), read.donePerson)
        assertTrue(read.isCompletionEntry)
    }

    @Test
    fun personWithoutDisplayName() {
        val todo = VTodo.new("done-1", "Hoover the hall", clock)
        todo.donePerson = DonePerson("alex", " ")
        assertTrue("X-KOMBU-DONE-BY:alex" in lines(todo))
        assertEquals(DonePerson("alex", null), again(todo).donePerson)
    }

    @Test
    fun choreProperties() {
        val todo = VTodo.new("chore-1", "Wipe the hob", clock)
        todo.interval = "P3D"
        todo.effort = "2"
        assertTrue(lines(todo).containsAll(listOf("X-KOMBU-INTERVAL:P3D", "X-KOMBU-EFFORT:2")))
        val read = again(todo)
        assertEquals("P3D", read.interval)
        assertEquals("2", read.effort)
        assertFalse(read.isCompletionEntry)
        assertNull(read.donePerson)
    }

    @Test
    fun clearingRemovesTheProperties() {
        val todo = task(
            "X-KOMBU-INTERVAL:P1W",
            "X-KOMBU-EFFORT:3",
            "X-KOMBU-DONE:1",
            "X-KOMBU-DONE-BY;CN=Sam:sam",
            "X-KOMBU-MONTHS:4,10",
            "X-KOMBU-ANYTIME:1",
            "X-OTHER-APP:value",
        )
        todo.months = null
        todo.isAnytime = false
        todo.interval = null
        todo.effort = null
        todo.isCompletionEntry = false
        todo.donePerson = null
        assertFalse(lines(todo).any { it.startsWith("X-KOMBU") })
        assertTrue("X-OTHER-APP:value" in lines(todo))
    }

    @Test
    fun chosenMonths() {
        val todo = VTodo.new("chore-1", "Swap jackets and shoes", clock)
        todo.months = "4,10"
        // A text value escapes its commas (RFC 5545, section 3.3.11); other writers may leave them unescaped.
        assertTrue("X-KOMBU-MONTHS:4\\,10" in lines(todo), lines(todo).toString())
        assertEquals("4,10", again(todo).months)
        assertEquals("10, 4,4", task("X-KOMBU-MONTHS: 10, 4,4").months)
        assertEquals("10, 4,4", task("X-KOMBU-MONTHS: 10\\, 4\\,4").months)
        assertNull(task("SUMMARY:Lamp").months)
    }

    @Test
    fun anytimeMarker() {
        val todo = VTodo.new("chore-1", "Clean the bin", clock)
        assertFalse(todo.isAnytime)
        todo.isAnytime = true
        assertTrue("X-KOMBU-ANYTIME:1" in lines(todo), lines(todo).toString())
        assertTrue(again(todo).isAnytime)
        todo.isAnytime = false
        assertFalse(lines(todo).any { it.startsWith("X-KOMBU-ANYTIME") })
        assertFalse(again(todo).isAnytime)
    }

    @Test
    fun otherAppsKeepMonthsAndMarker() {
        val todo = task("SUMMARY:Bin", "X-KOMBU-MONTHS:4,10", "X-KOMBU-ANYTIME:1")
        todo.summary = "Clean the bin"
        val read = again(todo)
        assertEquals("4,10", read.months)
        assertTrue(read.isAnytime)
    }

    @Test
    fun otherAppsKeepThem() {
        val todo = task("SUMMARY:Hoover", "X-KOMBU-INTERVAL:P1W", "X-OTHER-APP:value")
        todo.summary = "Hoover the hall"
        val read = again(todo)
        assertEquals("P1W", read.interval)
        assertTrue("X-OTHER-APP:value" in lines(read))
    }

    @Test
    fun unknownPropertiesSurviveSettingTheChoreProperties() {
        val todo =
            task("PRIORITY:1", "X-OTHER-APP:value", "BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-PT1H", "END:VALARM")
        todo.setDueDate(LocalDate.of(2027, 3, 10), berlin)
        todo.interval = "P1W"
        todo.addRelation("x", RelationType.SIBLING)
        val written = lines(todo)
        assertTrue(written.containsAll(listOf("PRIORITY:1", "X-OTHER-APP:value", "TRIGGER:-PT1H")), written.toString())
    }
}
