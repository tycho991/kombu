package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.VToDo
import java.time.ZoneOffset

/** The outcome of [VTodo.merge]. */
public sealed interface MergeResult {
    /** Both sides' changes fit together; [task] holds them, based on the server version. */
    public data class Merged(
        /** The merged task, marked as changed. */
        val task: VTodo,
    ) : MergeResult

    /** The same units were changed differently on both sides; nothing was merged. */
    public data class Collision(
        /** The colliding units: property names, [COMPLETION] or [REST]. */
        val units: Set<String>,
    ) : MergeResult

    /** Names of the units that are not a single property. */
    public companion object {
        /** `STATUS`, `COMPLETED` and `PERCENT-COMPLETE` together. */
        public const val COMPLETION: String = "COMPLETION"

        /** Every component and calendar property beside the task's own properties, such as reminders. */
        public const val REST: String = "REST"
    }
}

/** The per-property merge of design D7 of task-sync. */
internal object TaskMerge {
    /** Properties every write changes; they are never compared. */
    private val IGNORED = setOf(Property.DTSTAMP, Property.LAST_MODIFIED, Property.SEQUENCE)

    private val COMPLETION_PROPERTIES = setOf(Property.STATUS, Property.COMPLETED, Property.PERCENT_COMPLETE)

    private fun unitOf(name: String): String =
        if (name.uppercase() in COMPLETION_PROPERTIES) MergeResult.COMPLETION else name.uppercase()

    /**
     * The units of [todo], each as its lines in a fixed order, so that writers' property order does not count.
     * A completed task's completion unit is just its status: two people ticking off the same item at different
     * times made the same change.
     */
    fun units(todo: VTodo): Map<String, String> {
        val units = todo.task.propertyList.all
            .filterNot { it.name.uppercase() in IGNORED }
            .groupBy { unitOf(it.name) }
            .mapValues { (_, properties) -> properties.map { it.toString() }.sorted().joinToString("") }
            .toMutableMap()
        if (todo.status == TaskStatus.COMPLETED) units[MergeResult.COMPLETION] = TaskStatus.COMPLETED.name
        return units + (MergeResult.REST to rest(todo))
    }

    private fun rest(todo: VTodo): String = buildString {
        todo.calendar.propertyList.all.forEach { append(it) }
        todo.calendar.componentList.all.filterNot { it === todo.task }.forEach { append(it) }
        todo.task.componentList.all.forEach { append(it) }
    }

    fun merge(base: VTodo?, local: VTodo, server: VTodo, laterDueWins: Boolean = false): MergeResult {
        val baseUnits = base?.let(::units).orEmpty()
        val localUnits = units(local)
        val serverUnits = units(server)
        val names = localUnits.keys + serverUnits.keys
        val localChanged = names.filter { localUnits[it] != baseUnits[it] }.toSet()
        val serverChanged = names.filter { serverUnits[it] != baseUnits[it] }.toSet()
        val allCollisions = (localChanged intersect serverChanged).filter { localUnits[it] != serverUnits[it] }.toSet()
        // A due date moved by a tick here gives way to the later one (design D7 of household-chores).
        val laterDue = laterDueWins && Property.DUE in allCollisions
        // Learned store orders add up instead of colliding (design D2 of store-order).
        val aisles = STORE_AISLE in allCollisions
        val collisions = allCollisions - setOfNotNull(Property.DUE.takeIf { laterDue }, STORE_AISLE.takeIf { aisles })
        if (collisions.isNotEmpty()) return MergeResult.Collision(collisions)

        // Start from the side whose rest of the object wins, and apply the other side's changed property units.
        val restFromLocal = MergeResult.REST in localChanged && MergeResult.REST !in serverChanged
        val start = if (restFromLocal) local else server
        val other = if (restFromLocal) server else local
        val otherChanged = if (restFromLocal) serverChanged - localChanged else localChanged - serverChanged
        val merged = checkNotNull(VTodo.parse(start.toIcs(), local.clock))
        // Units both sides changed alike keep the start's value, such as the server's completion time.
        (otherChanged - MergeResult.REST).forEach { unit -> take(merged.task, other.task, unit) }
        if (laterDue) take(merged.task, laterDueOf(local, server).task, Property.DUE)
        if (aisles) mergeAisles(merged.task, base, local, server)
        merged.touch(listOfNotNull(local.sequence, server.sequence).maxOrNull())
        return MergeResult.Merged(merged)
    }

    /** The one of [local] and [server] with the later due date; [server] when they are equal or unreadable. */
    private fun laterDueOf(local: VTodo, server: VTodo): VTodo {
        val localDue = local.dueDate(ZoneOffset.UTC)
        val serverDue = server.dueDate(ZoneOffset.UTC)
        return if (localDue != null && (serverDue == null || localDue.isAfter(serverDue))) local else server
    }

    /** Replaces the properties of [unit] in [target] by copies of those in [source]. */
    private fun take(target: VToDo, source: VToDo, unit: String) {
        target.removeIf<VToDo> { unitOf(it.name) == unit }
        source.propertyList.all.filter { unitOf(it.name) == unit }.forEach { target.add<VToDo>(it.copy()) }
    }
}
