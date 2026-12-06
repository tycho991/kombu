package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.data.CalendarOutputter
import net.fortuna.ical4j.data.ParserException
import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.TextList
import net.fortuna.ical4j.model.component.VToDo
import net.fortuna.ical4j.model.property.Categories
import net.fortuna.ical4j.model.property.Completed
import net.fortuna.ical4j.model.property.Created
import net.fortuna.ical4j.model.property.DateProperty
import net.fortuna.ical4j.model.property.DtStamp
import net.fortuna.ical4j.model.property.Geo
import net.fortuna.ical4j.model.property.LastModified
import net.fortuna.ical4j.model.property.Location
import net.fortuna.ical4j.model.property.PercentComplete
import net.fortuna.ical4j.model.property.ProdId
import net.fortuna.ical4j.model.property.Sequence
import net.fortuna.ical4j.model.property.Status
import net.fortuna.ical4j.model.property.Summary
import net.fortuna.ical4j.model.property.Uid
import net.fortuna.ical4j.model.property.XProperty
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * One task of a CalDAV task list: an iCalendar object with a VTODO (design D3 of caldav-client).
 *
 * The accessors read and replace single properties of the task. Every other property, parameter and component,
 * such as reminders and the fields of other apps, is written back by [toIcs] as it was read (R1, R2). A change
 * through an accessor also sets `LAST-MODIFIED` and `DTSTAMP` and raises `SEQUENCE` when the task has one.
 */
public class VTodo private constructor(internal val calendar: Calendar, internal val clock: Clock) {
    /** The task Kombu edits: the VTODO without `RECURRENCE-ID`, or the first one. Other VTODOs stay untouched. */
    internal val task: VToDo = calendar.getComponents<VToDo>(Component.VTODO).let { tasks ->
        tasks.firstOrNull { it.getProperty<Property>(Property.RECURRENCE_ID).isEmpty } ?: tasks.first()
    }

    /** The task's unique id, `UID`. */
    public val uid: String? get() = text(Property.UID)

    /** The task's title, `SUMMARY`; `null` removes it. */
    public var summary: String?
        get() = text(Property.SUMMARY)
        set(value) = change { set(Property.SUMMARY, value?.let(::Summary)) }

    /** The values of all `CATEGORIES` properties in order; setting them writes one `CATEGORIES` property. */
    public var categories: List<String>
        get() = task.getProperties<Categories>(Property.CATEGORIES).flatMap { it.categories.texts }
        set(value) = change {
            task.removeAll<VToDo>(Property.CATEGORIES)
            if (value.isNotEmpty()) task.add<VToDo>(Categories(TextList(value)))
        }

    /** The task's `STATUS`, or `null` without one. */
    public val status: TaskStatus? get() = text(Property.STATUS)?.let(TaskStatus::of)

    /** When the task was completed, `COMPLETED`. */
    public val completed: Instant? get() = instant(Property.COMPLETED)

    /** Where the task is to be done, `LOCATION`; `null` removes it. */
    public var location: String?
        get() = text(Property.LOCATION)
        set(value) = change { set(Property.LOCATION, value?.let(::Location)) }

    /** The task's `GEO` position; `null` removes it. */
    public var geo: GeoPosition?
        get() = task.getProperty<Geo>(Property.GEO).orElse(null)?.let {
            GeoPosition(it.latitude.toDouble(), it.longitude.toDouble())
        }
        set(value) = change {
            set(Property.GEO, value?.let { Geo(BigDecimal.valueOf(it.latitude), BigDecimal.valueOf(it.longitude)) })
        }

    /**
     * How much of the item to buy, the text of `X-KOMBU-QUANTITY`, such as `500 g` (design D1 of
     * shopping-quantities); `null` removes the property. Other apps keep it as an unknown property.
     */
    public var quantity: String?
        get() = text(QUANTITY)
        set(value) = change { set(QUANTITY, value?.let { XProperty(QUANTITY, it) }) }

    /** When the task was created, `CREATED`. */
    public val created: Instant? get() = instant(Property.CREATED)

    /** When the task was last changed, `LAST-MODIFIED`. */
    public val lastModified: Instant? get() = instant(Property.LAST_MODIFIED)

    /** Marks the task completed [at] the given time, with `STATUS`, `COMPLETED` and `PERCENT-COMPLETE:100`. */
    public fun complete(at: Instant = now()) {
        change {
            set(Property.STATUS, Status(Status.VALUE_COMPLETED))
            set(Property.COMPLETED, Completed(at.truncatedTo(ChronoUnit.SECONDS)))
            set(Property.PERCENT_COMPLETE, PercentComplete(PERCENT_DONE))
        }
    }

    /** Opens a completed task again: `STATUS:NEEDS-ACTION`, `PERCENT-COMPLETE:0` and no `COMPLETED`. */
    public fun reopen() {
        change {
            set(Property.STATUS, Status(Status.VALUE_NEEDS_ACTION))
            set(Property.COMPLETED, null)
            set(Property.PERCENT_COMPLETE, PercentComplete(0))
        }
    }

    /**
     * Whether this task has the same content as [other]: the same properties and components, with `DTSTAMP`,
     * `LAST-MODIFIED` and `SEQUENCE` left out, because they change on every write (design D7 of task-sync).
     */
    public fun sameContent(other: VTodo): Boolean = TaskMerge.units(this) == TaskMerge.units(other)

    /** The whole iCalendar object as text, written without validation so that unusual content survives. */
    public fun toIcs(): String = StringWriter().also { CalendarOutputter(false).output(calendar, it) }.toString()

    private fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.SECONDS)

    internal fun text(name: String): String? = task.getProperty<Property>(name).orElse(null)?.value

    private fun instant(name: String): Instant? =
        task.getProperty<DateProperty<*>>(name).orElse(null)?.date?.let(Instant::from)

    /** Replaces the property [name] with [property], or removes it for `null`. */
    internal fun set(name: String, property: Property?) {
        if (property == null) task.removeAll<VToDo>(name) else task.replace<VToDo>(property)
    }

    /** Applies [edit] and marks the task as changed, as RFC 5545 asks. */
    internal inline fun change(edit: () -> Unit) {
        edit()
        touch(sequence)
    }

    /** Sets `LAST-MODIFIED` and `DTSTAMP` to now and `SEQUENCE` past [sequence], when there is one. */
    internal fun touch(sequence: Int?) {
        val now = now()
        task.replace<VToDo>(LastModified(now))
        task.replace<VToDo>(DtStamp(now))
        if (sequence != null) task.replace<VToDo>(Sequence(sequence + 1))
    }

    /** The task's `SEQUENCE`, or `null` without one. */
    internal val sequence: Int? get() = task.getProperty<Sequence>(Property.SEQUENCE).map { it.sequenceNo }.orElse(null)

    /** Creates and reads tasks. */
    public companion object {
        private const val PERCENT_DONE = 100
        private const val QUANTITY = "X-KOMBU-QUANTITY"
        private const val PRODUCT = "-//Kombu//Kombu//EN"

        /**
         * Reads an iCalendar object, or returns `null` for text that is no iCalendar or holds no VTODO.
         * The [clock] gives the time of later changes.
         */
        public fun parse(ics: String, clock: Clock = Clock.systemUTC()): VTodo? {
            val calendar = try {
                CalendarBuilder().build(StringReader(ics))
            } catch (_: ParserException) {
                null
            } catch (_: IOException) {
                null
            }
            return calendar?.takeIf { it.getComponents<VToDo>(Component.VTODO).isNotEmpty() }?.let { VTodo(it, clock) }
        }

        /**
         * Merges the [local] and the [server] version of a task, both derived from [base], property by property
         * (design D7 of task-sync). A property changed on one side only takes that side's value; one changed
         * identically on both sides takes that value. `STATUS`, `COMPLETED` and `PERCENT-COMPLETE` count as one
         * unit, and so do all components and calendar properties beside the task's own properties. When a unit
         * was changed differently on both sides, the result is a [MergeResult.Collision]. A [base] of `null`, for a
         * task created on both sides, makes every difference a collision.
         *
         * With [laterDueWins], a `DUE` changed differently on both sides takes the later date instead of colliding,
         * for a chore whose local due date was moved by ticking it off (design D7 of household-chores).
         */
        public fun merge(base: VTodo?, local: VTodo, server: VTodo, laterDueWins: Boolean = false): MergeResult =
            TaskMerge.merge(base, local, server, laterDueWins)

        /** Creates a new task with [uid] and [summary], created and stamped now by [clock]. */
        public fun new(uid: String, summary: String, clock: Clock = Clock.systemUTC()): VTodo {
            val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
            val task = VToDo(false)
                .add<VToDo>(Uid(uid))
                .add<VToDo>(DtStamp(now))
                .add<VToDo>(Created(now))
                .add<VToDo>(Summary(summary))
            val calendar = Calendar()
                .add<Calendar>(ProdId(PRODUCT))
                .add<Calendar>(ImmutableVersion.VERSION_2_0)
                .add<Calendar>(task)
            return VTodo(calendar, clock)
        }
    }
}

/** The `STATUS` of a task (RFC 5545, section 3.8.1.11). */
public enum class TaskStatus(
    /** The value as written in iCalendar. */
    public val value: String?,
) {
    /** Still to do. */
    NEEDS_ACTION(Status.VALUE_NEEDS_ACTION),

    /** Being done. */
    IN_PROCESS(Status.VALUE_IN_PROCESS),

    /** Done. */
    COMPLETED(Status.VALUE_COMPLETED),

    /** Given up. */
    CANCELLED(Status.VALUE_CANCELLED),

    /** Any other value, such as one invented by another app. */
    OTHER(null),
    ;

    internal companion object {
        fun of(value: String): TaskStatus = entries.firstOrNull { it.value.equals(value, ignoreCase = true) } ?: OTHER
    }
}

/** A `GEO` position in degrees. */
public data class GeoPosition(
    /** Latitude, positive to the north. */
    val latitude: Double,
    /** Longitude, positive to the east. */
    val longitude: Double,
)
