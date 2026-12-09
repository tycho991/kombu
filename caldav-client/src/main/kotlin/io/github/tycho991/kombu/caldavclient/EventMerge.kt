package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.VTimeZone
import net.fortuna.ical4j.model.component.VEvent as ICalEvent

/** The outcome of [VEvent.merge]. */
public sealed interface EventMergeResult {
    /** Both sides' changes fit together; [event] holds them. */
    public data class Merged(
        /** The merged event, marked as changed. */
        val event: VEvent,
    ) : EventMergeResult

    /** The same units were changed differently on both sides; nothing was merged. */
    public data class Collision(
        /** The colliding units: property names or one of the unit names of the companion. */
        val units: Set<String>,
    ) : EventMergeResult

    /** Names of the units that are not a single property. */
    public companion object {
        /** `DTSTART`, `DTEND` and `DURATION` together. */
        public const val TIME: String = "TIME"

        /** `X-KOMBU-RECIPE` and `URL` together. */
        public const val RECIPE: String = "RECIPE"

        /** `X-KOMBU-SERVINGS` and the servings lines of the description together. */
        public const val SERVINGS: String = "SERVINGS"

        /** The lines of the description that are no servings lines. */
        public const val DESCRIPTION: String = "DESCRIPTION"

        /** Every component and calendar property beside the event's own properties, such as reminders. */
        public const val REST: String = "REST"
    }
}

/** The per-unit merge of design D2 and D7 of meal-plan, built like the merge of tasks. */
internal object EventMerge {
    /** Properties every write changes; they are never compared. */
    private val IGNORED = setOf(Property.DTSTAMP, Property.LAST_MODIFIED, Property.SEQUENCE)

    private val UNITS = mapOf(
        Property.DTSTART to EventMergeResult.TIME,
        Property.DTEND to EventMergeResult.TIME,
        Property.DURATION to EventMergeResult.TIME,
        "X-KOMBU-RECIPE" to EventMergeResult.RECIPE,
        Property.URL to EventMergeResult.RECIPE,
        "X-KOMBU-SERVINGS" to EventMergeResult.SERVINGS,
    )

    private fun unitOf(name: String): String = UNITS[name.uppercase()] ?: name.uppercase()

    /** The units of [event], each as its lines in a fixed order, so that writers' property order does not count. */
    fun units(event: VEvent): Map<String, String> {
        val units = event.event.propertyList.all
            .filterNot { it.name.uppercase() in IGNORED || it.name.uppercase() == Property.DESCRIPTION }
            .groupBy { unitOf(it.name) }
            .mapValues { (_, properties) -> properties.map { it.toString() }.sorted().joinToString("") }
            .toMutableMap()
        val lines = event.description?.lines().orEmpty()
        val servingsLines = lines.filter(ServingsLines::isServingsLine).joinToString("\n")
        units[EventMergeResult.SERVINGS] = units[EventMergeResult.SERVINGS].orEmpty() + "|" + servingsLines
        ServingsLines.otherLines(event.description).takeIf { it.isNotEmpty() }?.let {
            units[EventMergeResult.DESCRIPTION] = it.joinToString("\n")
        }
        return units + (EventMergeResult.REST to rest(event))
    }

    /** The rest of the object; zone definitions are left out, because a move adds one (see [addZones]). */
    private fun rest(event: VEvent): String = buildString {
        event.calendar.propertyList.all.forEach { append(it) }
        event.calendar.componentList.all
            .filterNot { it === event.event || it is VTimeZone }
            .forEach { append(it) }
        event.event.componentList.all.forEach { append(it) }
    }

    fun merge(base: VEvent?, local: VEvent, server: VEvent): EventMergeResult {
        val baseUnits = base?.let(::units).orEmpty()
        val localUnits = units(local)
        val serverUnits = units(server)
        val names = localUnits.keys + serverUnits.keys
        val localChanged = names.filter { localUnits[it] != baseUnits[it] }.toSet()
        val serverChanged = names.filter { serverUnits[it] != baseUnits[it] }.toSet()
        val collisions = (localChanged intersect serverChanged).filter { localUnits[it] != serverUnits[it] }.toSet()
        if (collisions.isNotEmpty()) return EventMergeResult.Collision(collisions)

        // Start from the side whose rest of the object wins, and apply the other side's changed units.
        val restFromLocal = EventMergeResult.REST in localChanged && EventMergeResult.REST !in serverChanged
        val start = if (restFromLocal) local else server
        val other = if (restFromLocal) server else local
        val otherChanged = if (restFromLocal) serverChanged - localChanged else localChanged - serverChanged
        val merged = checkNotNull(VEvent.parse(start.toIcs(), local.clock))
        (otherChanged - EventMergeResult.REST).forEach { unit -> take(merged, other, unit) }
        addZones(merged, other)
        merged.touch(listOfNotNull(local.sequence, server.sequence).maxOrNull())
        return EventMergeResult.Merged(merged)
    }

    /** Replaces the unit [unit] in [target] by a copy of the one in [source]. */
    private fun take(target: VEvent, source: VEvent, unit: String) {
        val targetLines = target.description?.lines().orEmpty()
        val sourceLines = source.description?.lines().orEmpty()
        when (unit) {
            EventMergeResult.DESCRIPTION -> target.setDescription(
                targetLines.filter(ServingsLines::isServingsLine) + ServingsLines.otherLines(source.description),
            )

            else -> {
                if (unit == EventMergeResult.SERVINGS) {
                    target.setDescription(
                        sourceLines.filter(ServingsLines::isServingsLine) +
                            ServingsLines.otherLines(target.description),
                    )
                }
                target.event.removeIf<ICalEvent> { inUnit(it, unit) }
                source.event.propertyList.all
                    .filter { inUnit(it, unit) }
                    .forEach { target.event.add<ICalEvent>(it.copy()) }
            }
        }
    }

    /** Whether [property] belongs to [unit]; the description is split between two units and handled apart. */
    private fun inUnit(property: Property, unit: String): Boolean =
        property.name.uppercase() != Property.DESCRIPTION && unitOf(property.name) == unit

    /** Copies the zone definitions of [source] that [target] lacks, so that a time taken from it stays defined. */
    private fun addZones(target: VEvent, source: VEvent) {
        val known = target.calendar.getComponents<VTimeZone>(Component.VTIMEZONE).map { it.timeZoneId?.value }.toSet()
        source.calendar.getComponents<VTimeZone>(Component.VTIMEZONE)
            .filter { it.timeZoneId?.value !in known }
            .forEach { target.calendar.add<net.fortuna.ical4j.model.Calendar>(it.copy()) }
    }
}
