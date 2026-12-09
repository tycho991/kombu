package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.data.CalendarOutputter
import net.fortuna.ical4j.data.ParserException
import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.Period
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.TimeZoneRegistryFactory
import net.fortuna.ical4j.model.component.VTimeZone
import net.fortuna.ical4j.model.property.Created
import net.fortuna.ical4j.model.property.DateListProperty
import net.fortuna.ical4j.model.property.DateProperty
import net.fortuna.ical4j.model.property.Description
import net.fortuna.ical4j.model.property.DtEnd
import net.fortuna.ical4j.model.property.DtStamp
import net.fortuna.ical4j.model.property.DtStart
import net.fortuna.ical4j.model.property.LastModified
import net.fortuna.ical4j.model.property.ProdId
import net.fortuna.ical4j.model.property.RRule
import net.fortuna.ical4j.model.property.Sequence
import net.fortuna.ical4j.model.property.Summary
import net.fortuna.ical4j.model.property.Uid
import net.fortuna.ical4j.model.property.Url
import net.fortuna.ical4j.model.property.XProperty
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.Temporal
import java.time.temporal.TemporalAmount
import net.fortuna.ical4j.model.component.VEvent as ICalEvent
import net.fortuna.ical4j.model.property.Duration as DurationProperty

/**
 * One event of a CalDAV calendar: an iCalendar object with a VEVENT (design D2 of meal-plan).
 *
 * The accessors read and replace single properties of the event. Every other property, parameter and component,
 * such as reminders, attendees, recurrence rules and the fields of other apps, is written back by [toIcs] as it was
 * read (R1, R2). A change through an accessor also sets `LAST-MODIFIED` and `DTSTAMP`, and raises `SEQUENCE` when
 * the event has one or when its time changes.
 */
// Each function reads or writes one part of the event, as the iCalendar properties are many; splitting the class
// would split the one object every change must keep whole.
@Suppress("TooManyFunctions")
public class VEvent private constructor(internal val calendar: Calendar, internal val clock: Clock) {
    /** The event Kombu edits: the VEVENT without `RECURRENCE-ID`, or the first one. Other VEVENTs stay untouched. */
    internal val event: ICalEvent = calendar.getComponents<ICalEvent>(Component.VEVENT).let { events ->
        events.firstOrNull { it.getProperty<Property>(Property.RECURRENCE_ID).isEmpty } ?: events.first()
    }

    /** The event's unique id, `UID`. */
    public val uid: String? get() = text(Property.UID)

    /** The event's title, `SUMMARY`; `null` removes it. */
    public var summary: String?
        get() = text(Property.SUMMARY)
        set(value) = change { set(Property.SUMMARY, value?.let(::Summary)) }

    /** The event's `DESCRIPTION`, or `null` without one. */
    public val description: String? get() = text(Property.DESCRIPTION)

    /** The event's `URL`, or `null` without one. */
    public val url: String? get() = text(Property.URL)

    /** When the event was created, `CREATED`. */
    public val created: Instant? get() = instant(Property.CREATED)

    /** When the event was last changed, `LAST-MODIFIED`. */
    public val lastModified: Instant? get() = instant(Property.LAST_MODIFIED)

    /** The event's `SEQUENCE`, or `null` without one. */
    public val sequence: Int? get() = event.getProperty<Sequence>(Property.SEQUENCE).map { it.sequenceNo }.orElse(null)

    /** Whether the event repeats: it has `RRULE` or `RDATE`, or the object holds overrides of single occurrences. */
    public val recurring: Boolean
        get() = event.getProperty<Property>(Property.RRULE).isPresent ||
            event.getProperty<Property>(Property.RDATE).isPresent ||
            calendar.getComponents<ICalEvent>(Component.VEVENT).any { it !== event }

    /**
     * When the event takes place, with dates and floating times read in [zone]. An event without `DTSTART` gives
     * `null`. Without `DTEND` and `DURATION`, an all-day event lasts one day and any other event no time.
     */
    public fun times(zone: ZoneId): EventTimes? = timesOf(event, zone)

    /**
     * The occurrences of the event that overlap the period from [from] to [to], read in [zone], in order of their
     * start. An event that does not repeat has at most one. For a repeating event, they follow its `RRULE`s and
     * `RDATE`s without its `EXDATE`s; an occurrence overridden in the same object takes the override's time.
     */
    public fun occurrences(from: Instant, to: Instant, zone: ZoneId): List<EventTimes> {
        val first = times(zone) ?: return emptyList()
        val all = if (recurring) recurrences(first, from, to, zone) else listOf(first)
        return all.filter { it.overlaps(from, to) }.sortedBy { it.start }
    }

    /**
     * Moves the event to the time from [start] to [end], written with the time zone of [start] and that zone's
     * definition. A `DURATION` is replaced by `DTEND`. `SEQUENCE` is raised, starting from 0, as RFC 5545 asks
     * for a changed time.
     */
    public fun setTime(start: ZonedDateTime, end: ZonedDateTime) {
        event.removeAll<ICalEvent>(Property.DURATION)
        event.replace<ICalEvent>(DtStart(written(start)))
        event.replace<ICalEvent>(DtEnd(written(end.withZoneSameInstant(start.zone))))
        addZone(start.zone)
        touch(sequence ?: 0)
    }

    /**
     * The id of the Cookbook recipe the event stands for: the text of `X-KOMBU-RECIPE`, or else the id in the
     * event's `URL` when it is a recipe link of the Cookbook web interface on [server] (design D2 of meal-plan).
     * Without a [server], only `X-KOMBU-RECIPE` counts.
     */
    public fun recipe(server: HttpUrl? = null): String? =
        text(RECIPE)?.takeIf { it.isNotBlank() } ?: server?.let { url?.let { link -> recipeIdOf(link, server) } }

    /** Sets the recipe [id] on [server]: `X-KOMBU-RECIPE` and the recipe's link as `URL`. */
    public fun setRecipe(id: String, server: HttpUrl) {
        change {
            set(RECIPE, XProperty(RECIPE, id))
            set(Property.URL, Url(URI(recipeLink(id, server))))
        }
    }

    /** Removes the recipe: `X-KOMBU-RECIPE` and `URL`. */
    public fun clearRecipe() {
        change {
            set(RECIPE, null)
            set(Property.URL, null)
        }
    }

    /**
     * The servings the meal is planned for: the whole number in `X-KOMBU-SERVINGS`, or, without that property, the
     * number of a servings line of the description in a known language. An unreadable property gives `null`.
     */
    public val servings: Int?
        get() {
            val property = event.getProperty<Property>(SERVINGS).orElse(null)
            return if (property != null) {
                property.value.trim().toIntOrNull()?.takeIf { it > 0 }
            } else {
                description?.lines()?.firstNotNullOfOrNull(ServingsLines::servingsOf)
            }
        }

    /**
     * Sets [count] servings: `X-KOMBU-SERVINGS` and the description line [wording], such as `4 Portionen`, which
     * replaces every servings line in a known language and comes first. Every other line stays as it was.
     */
    public fun setServings(count: Int, wording: String) {
        require(count > 0) { "Servings must be positive" }
        change {
            set(SERVINGS, XProperty(SERVINGS, count.toString()))
            setDescription(listOf(wording) + ServingsLines.otherLines(description))
        }
    }

    /** Removes the servings: `X-KOMBU-SERVINGS` and every servings line of the description. */
    public fun clearServings() {
        change {
            set(SERVINGS, null)
            setDescription(ServingsLines.otherLines(description))
        }
    }

    /**
     * Whether this event has the same content as [other]: the same properties and components, with `DTSTAMP`,
     * `LAST-MODIFIED` and `SEQUENCE` left out, because they change on every write.
     */
    public fun sameContent(other: VEvent): Boolean = EventMerge.units(this) == EventMerge.units(other)

    /** The whole iCalendar object as text, written without validation so that unusual content survives. */
    public fun toIcs(): String = StringWriter().also { CalendarOutputter(false).output(calendar, it) }.toString()

    internal fun setDescription(lines: List<String>) {
        set(Property.DESCRIPTION, lines.takeIf { it.isNotEmpty() }?.let { Description(it.joinToString("\n")) })
    }

    /** Adds the definition of [zone] unless the object has one with its id, or the zone is UTC. */
    internal fun addZone(zone: ZoneId) {
        if (zone.normalized() is ZoneOffset) return
        val known = calendar.getComponents<VTimeZone>(Component.VTIMEZONE).any { it.timeZoneId?.value == zone.id }
        if (known) return
        val definition = TimeZoneRegistryFactory.getInstance().createRegistry().getTimeZone(zone.id)?.vTimeZone
        if (definition != null) calendar.add<Calendar>(definition.copy())
    }

    private fun recurrences(first: EventTimes, from: Instant, to: Instant, zone: ZoneId): List<EventTimes> {
        val length = java.time.Duration.between(first.start, first.end)
        val seed = seedOf(event.getProperty<DtStart<Temporal>>(Property.DTSTART).get().date, zone)
        val period = if (seed is LocalDate) {
            Period(from.atZone(zone).toLocalDate().minusDays(length.toDays() + 1), to.atZone(zone).toLocalDate())
        } else {
            Period(from.minus(length).atZone(zone), to.atZone(zone))
        }
        val starts = sortedSetOf(first.start)
        event.getProperties<RRule<Temporal>>(Property.RRULE).forEach { rule ->
            rule.recur.getDates(seed, period).forEach { starts += it.toInstant(zone) }
        }
        dates(Property.RDATE, zone).forEach { starts += it }
        starts -= dates(Property.EXDATE, zone).toSet()
        val overrides = calendar.getComponents<ICalEvent>(Component.VEVENT).filter { it !== event }
        starts -= overrides.mapNotNull { override ->
            override.getProperty<DateProperty<Temporal>>(Property.RECURRENCE_ID).orElse(null)?.date?.toInstant(zone)
        }.toSet()
        return starts.map { EventTimes(it, it.plus(length), first.allDay) } + overrides.mapNotNull { timesOf(it, zone) }
    }

    private fun dates(name: String, zone: ZoneId): List<Instant> =
        event.getProperties<DateListProperty<Temporal>>(name).flatMap { property ->
            property.dates.map { it.toInstant(zone) }
        }

    private fun text(name: String): String? = event.getProperty<Property>(name).orElse(null)?.value

    private fun instant(name: String): Instant? =
        event.getProperty<DateProperty<*>>(name).orElse(null)?.date?.let(Instant::from)

    /** Replaces the property [name] with [property], or removes it for `null`. */
    private fun set(name: String, property: Property?) {
        if (property == null) event.removeAll<ICalEvent>(name) else event.replace<ICalEvent>(property)
    }

    /** Applies [edit] and marks the event as changed, as RFC 5545 asks. */
    private inline fun change(edit: () -> Unit) {
        edit()
        touch(sequence)
    }

    /** Sets `LAST-MODIFIED` and `DTSTAMP` to now and `SEQUENCE` past [sequence], when there is one. */
    internal fun touch(sequence: Int?) {
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        event.replace<ICalEvent>(LastModified(now))
        event.replace<ICalEvent>(DtStamp(now))
        if (sequence != null) event.replace<ICalEvent>(Sequence(sequence + 1))
    }

    /** Creates and reads events. */
    public companion object {
        private const val RECIPE = "X-KOMBU-RECIPE"
        private const val SERVINGS = "X-KOMBU-SERVINGS"
        private const val PRODUCT = "-//Kombu//Kombu//EN"
        private const val COOKBOOK = "index.php/apps/cookbook/"
        private val RECIPE_FRAGMENT = Regex("""/?recipe/([^/?#]+)/?""")

        /**
         * Reads an iCalendar object, or returns `null` for text that is no iCalendar or holds no VEVENT.
         * The [clock] gives the time of later changes.
         */
        public fun parse(ics: String, clock: Clock = Clock.systemUTC()): VEvent? {
            val calendar = try {
                CalendarBuilder().build(StringReader(ics))
            } catch (_: ParserException) {
                null
            } catch (_: IOException) {
                null
            }
            return calendar?.takeIf { it.getComponents<ICalEvent>(Component.VEVENT).isNotEmpty() }
                ?.let { VEvent(it, clock) }
        }

        /**
         * Merges the [local] and the [server] version of an event, both derived from [base], per unit (design D2 of
         * meal-plan): the title, the time, the servings, the recipe, the rest of the description, every other
         * property, and the rest of the object. A unit changed on one side only takes that side's value; one changed
         * identically on both sides takes that value. A unit changed differently on both sides makes the result an
         * [EventMergeResult.Collision]. A [base] of `null` makes every difference a collision.
         */
        public fun merge(base: VEvent?, local: VEvent, server: VEvent): EventMergeResult =
            EventMerge.merge(base, local, server)

        /**
         * Creates a new event with [uid] and [summary] from [start] to [end], written with the time zone of [start]
         * and that zone's definition, created and stamped now by [clock].
         */
        public fun create(
            uid: String,
            summary: String,
            start: ZonedDateTime,
            end: ZonedDateTime,
            clock: Clock = Clock.systemUTC(),
        ): VEvent {
            val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
            val event = ICalEvent(false)
                .add<ICalEvent>(Uid(uid))
                .add<ICalEvent>(DtStamp(now))
                .add<ICalEvent>(Created(now))
                .add<ICalEvent>(LastModified(now))
                .add<ICalEvent>(Summary(summary))
                .add<ICalEvent>(DtStart(written(start)))
                .add<ICalEvent>(DtEnd(written(end.withZoneSameInstant(start.zone))))
            val calendar = Calendar()
                .add<Calendar>(ProdId(PRODUCT))
                .add<Calendar>(ImmutableVersion.VERSION_2_0)
                .add<Calendar>(event)
            return VEvent(calendar, clock).also { it.addZone(start.zone) }
        }

        /** The link to the recipe [id] in the Cookbook web interface on [server]. */
        public fun recipeLink(id: String, server: HttpUrl): String =
            server.newBuilder().addPathSegments(COOKBOOK).fragment("/recipe/$id").build().toString()

        /** The recipe id of [link] when it is a recipe link of the Cookbook web interface on [server]. */
        public fun recipeIdOf(link: String, server: HttpUrl): String? {
            val url = link.toHttpUrlOrNull() ?: return null
            val cookbook = server.newBuilder().addPathSegments(COOKBOOK).build()
            val sameApp = url.host == cookbook.host && url.port == cookbook.port &&
                url.encodedPath.trimEnd('/') == cookbook.encodedPath.trimEnd('/')
            return if (sameApp) url.fragment?.let { RECIPE_FRAGMENT.matchEntire(it)?.groupValues?.get(1) } else null
        }

        /** A time as written: in UTC as an instant, so that it is written with `Z`, otherwise with its zone. */
        private fun written(time: ZonedDateTime): Temporal {
            val seconds = time.truncatedTo(ChronoUnit.SECONDS)
            return if (seconds.zone.normalized() is ZoneOffset) seconds.toInstant() else seconds
        }

        internal fun timesOf(event: ICalEvent, zone: ZoneId): EventTimes? {
            val start = event.getProperty<DtStart<Temporal>>(Property.DTSTART).orElse(null)?.date ?: return null
            val allDay = start is LocalDate
            val begin = start.toInstant(zone)
            val endDate = event.getProperty<DtEnd<Temporal>>(Property.DTEND).orElse(null)?.date
            val duration = event.getProperty<DurationProperty>(Property.DURATION).orElse(null)?.duration
            val end = when {
                endDate != null -> endDate.toInstant(zone)
                duration != null -> start.plusAmount(duration, zone)
                start is LocalDate -> start.plusDays(1).atStartOfDay(zone).toInstant()
                else -> begin
            }
            return EventTimes(begin, maxOf(begin, end), allDay)
        }

        private fun Temporal.plusAmount(amount: TemporalAmount, zone: ZoneId): Instant = when (this) {
            is LocalDate -> atStartOfDay(zone).plus(amount).toInstant()
            is LocalDateTime -> atZone(zone).plus(amount).toInstant()
            is ZonedDateTime -> plus(amount).toInstant()
            is OffsetDateTime -> plus(amount).toInstant()
            else -> toInstant(zone).atZone(ZoneOffset.UTC).plus(amount).toInstant()
        }

        /** The start of the recurrence as a date or a zoned time, the types ical4j's recurrence rules expand. */
        private fun seedOf(start: Temporal, zone: ZoneId): Temporal = when (start) {
            is LocalDate, is ZonedDateTime -> start
            is LocalDateTime -> start.atZone(zone)
            is OffsetDateTime -> start.toZonedDateTime()
            else -> start.toInstant(zone).atZone(ZoneOffset.UTC)
        }

        internal fun Temporal.toInstant(zone: ZoneId): Instant = when (this) {
            is Instant -> this
            is ZonedDateTime -> toInstant()
            is OffsetDateTime -> toInstant()
            is LocalDateTime -> atZone(zone).toInstant()
            is LocalDate -> atStartOfDay(zone).toInstant()
            else -> Instant.from(this)
        }
    }
}

/** When an event or one occurrence of it takes place. */
public data class EventTimes(
    /** The start. */
    val start: Instant,
    /** The end, not before the start. */
    val end: Instant,
    /** Whether the event lasts whole days, starting at midnight in the zone it was read in. */
    val allDay: Boolean,
) {
    /** Whether these times overlap the period from [from] to [to]; an event of no length counts at its start. */
    public fun overlaps(from: Instant, to: Instant): Boolean =
        start < to && (end > from || (end == start && start >= from))
}

/**
 * The servings lines of event descriptions in the languages Kombu knows (design D2 of meal-plan), such as
 * `4 servings` or `4 Portionen`. Kombu writes them in the app's language and reads them in any of these.
 */
public object ServingsLines {
    /** The words for servings after the number, singular and plural, per language. */
    private val WORDS = mapOf(
        "en" to listOf("serving", "servings"),
        "de" to listOf("Portion", "Portionen"),
    )

    private val LINE = Regex(
        """\s*(\d+)\s+(${WORDS.values.flatten().joinToString("|") { Regex.escape(it) }})\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** The servings of [line] when it is a servings line in a known language, such as 4 for `4 Portionen`. */
    public fun servingsOf(line: String): Int? = LINE.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull()
        ?.takeIf { it > 0 }

    /** Whether [line] is a servings line in a known language. */
    public fun isServingsLine(line: String): Boolean = LINE.matches(line)

    /** The lines of [description] that are no servings lines, in order. */
    public fun otherLines(description: String?): List<String> =
        description?.lines()?.filterNot(::isServingsLine)?.dropWhile { it.isBlank() }.orEmpty()
}
