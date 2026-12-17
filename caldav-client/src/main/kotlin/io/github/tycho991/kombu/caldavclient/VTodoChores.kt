package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.model.Parameter
import net.fortuna.ical4j.model.ParameterList
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.VToDo
import net.fortuna.ical4j.model.parameter.Cn
import net.fortuna.ical4j.model.parameter.RelType
import net.fortuna.ical4j.model.property.DateProperty
import net.fortuna.ical4j.model.property.Due
import net.fortuna.ical4j.model.property.RelatedTo
import net.fortuna.ical4j.model.property.XProperty
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.Temporal

// The task properties of household chores (spec caldav-tasks "Task due date", "Task relations" and "Chore and
// completion properties"; design D3 and D4 of household-chores, D4 of fixed-month-and-anytime-chores).

private const val INTERVAL = "X-KOMBU-INTERVAL"
private const val MONTHS = "X-KOMBU-MONTHS"
private const val ANYTIME = "X-KOMBU-ANYTIME"
private const val EFFORT = "X-KOMBU-EFFORT"
private const val DONE = "X-KOMBU-DONE"
private const val DONE_BY = "X-KOMBU-DONE-BY"
private const val MARKER_VALUE = "1"

/** The type of a `RELATED-TO` relation (RFC 5545, section 3.2.15). */
public enum class RelationType {
    /** The other task is the parent; also the type of a relation without `RELTYPE`. */
    PARENT,

    /** The other task is a child. */
    CHILD,

    /** The other task is a sibling, which other apps do not nest. */
    SIBLING,

    /** Any other type, such as one invented by another app. */
    OTHER,
}

/** One `RELATED-TO` of a task: the [uid] of the other task and the relation's [type]. */
public data class TaskRelation(
    /** The unique id of the other task. */
    val uid: String,
    /** How the tasks are related. */
    val type: RelationType,
)

/** The person who did a chore, as stored in `X-KOMBU-DONE-BY`. */
public data class DonePerson(
    /** The login name of the person's Nextcloud account, the property's value. */
    val login: String,
    /** The display name, the parameter `CN`, or `null` without one. */
    val displayName: String?,
)

/**
 * The day the task is due, from `DUE`: a date as it is, a date with time as the day of that time in [zone], and a
 * floating time as its day; `null` without a due date.
 */
public fun VTodo.dueDate(zone: ZoneId): LocalDate? =
    task.getProperty<DateProperty<Temporal>>(Property.DUE).orElse(null)?.date?.let { it.toDate(zone) }

/**
 * Sets the all-day due date `DUE;VALUE=DATE`, or removes `DUE` for `null`. A `DTSTART` is kept only when it lies
 * before the new due date, so that the task stays valid; it is read in [zone] when it has a time.
 */
public fun VTodo.setDueDate(date: LocalDate?, zone: ZoneId) {
    change {
        set(Property.DUE, date?.let { Due<LocalDate>(it) })
        val start = task.getProperty<DateProperty<Temporal>>(Property.DTSTART).orElse(null)?.date?.toDate(zone)
        if (date != null && start != null && !start.isBefore(date)) set(Property.DTSTART, null)
    }
}

/** The task's `RELATED-TO` properties in order; a relation without `RELTYPE` has the type [RelationType.PARENT]. */
public val VTodo.relations: List<TaskRelation>
    get() = task.getProperties<RelatedTo>(Property.RELATED_TO).map { property ->
        val type = property.getParameter<RelType>(Parameter.RELTYPE).orElse(null)?.value
        TaskRelation(property.value, relationType(type))
    }

/** Adds a `RELATED-TO` to the task with the unique id [uid] and the relation [type], one of the three known ones. */
public fun VTodo.addRelation(uid: String, type: RelationType) {
    val relType = when (type) {
        RelationType.PARENT -> RelType.PARENT
        RelationType.CHILD -> RelType.CHILD
        RelationType.SIBLING -> RelType.SIBLING
        RelationType.OTHER -> throw IllegalArgumentException("A relation of another type cannot be added")
    }
    change { task.add<VToDo>(RelatedTo(ParameterList(listOf(relType)), uid)) }
}

/** The interval of a chore, the text of `X-KOMBU-INTERVAL`, such as `P1W`; `null` removes the property. */
public var VTodo.interval: String?
    get() = text(INTERVAL)
    set(value) = change { set(INTERVAL, value?.let { XProperty(INTERVAL, it) }) }

/**
 * The chosen months of a chore on fixed months, the text of `X-KOMBU-MONTHS`, such as `4,10`; `null` removes the
 * property. Reading the months is left to the module `chores`.
 */
public var VTodo.months: String?
    get() = text(MONTHS)
    set(value) = change { set(MONTHS, value?.let { XProperty(MONTHS, it) }) }

/** Whether the chore is done anytime, marked by `X-KOMBU-ANYTIME:1`; `false` removes the marker. */
public var VTodo.isAnytime: Boolean
    get() = text(ANYTIME) != null
    set(value) = change { set(ANYTIME, if (value) XProperty(ANYTIME, MARKER_VALUE) else null) }

/** The effort of a chore or completion, the text of `X-KOMBU-EFFORT`, such as `2`; `null` removes the property. */
public var VTodo.effort: String?
    get() = text(EFFORT)
    set(value) = change { set(EFFORT, value?.let { XProperty(EFFORT, it) }) }

/** Whether the task is the entry of a completion, marked by `X-KOMBU-DONE`; `false` removes the marker. */
public var VTodo.isCompletionEntry: Boolean
    get() = text(DONE) != null
    set(value) = change { set(DONE, if (value) XProperty(DONE, MARKER_VALUE) else null) }

/** The person of a completion, `X-KOMBU-DONE-BY;CN=<display name>:<login name>`; `null` removes the property. */
public var VTodo.donePerson: DonePerson?
    get() = task.getProperty<Property>(DONE_BY).orElse(null)?.let { property ->
        DonePerson(property.value, property.getParameter<Parameter>(Parameter.CN).orElse(null)?.value)
    }
    set(value) = change {
        set(
            DONE_BY,
            value?.let { person ->
                val parameters = listOfNotNull(person.displayName?.takeIf(String::isNotBlank)?.let(::Cn))
                XProperty(DONE_BY, ParameterList(parameters), person.login)
            },
        )
    }

private fun relationType(value: String?): RelationType = when {
    value == null || value.equals("PARENT", ignoreCase = true) -> RelationType.PARENT
    value.equals("CHILD", ignoreCase = true) -> RelationType.CHILD
    value.equals("SIBLING", ignoreCase = true) -> RelationType.SIBLING
    else -> RelationType.OTHER
}

private fun Temporal.toDate(zone: ZoneId): LocalDate = when (this) {
    is LocalDate -> this
    is LocalDateTime -> toLocalDate()
    is ZonedDateTime -> withZoneSameInstant(zone).toLocalDate()
    is OffsetDateTime -> atZoneSameInstant(zone).toLocalDate()
    is Instant -> atZone(zone).toLocalDate()
    else -> LocalDate.from(this)
}
