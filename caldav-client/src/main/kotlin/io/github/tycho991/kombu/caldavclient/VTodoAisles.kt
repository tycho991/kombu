package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.component.VToDo
import net.fortuna.ical4j.model.property.XProperty
import java.util.Locale

// The learned order of a store on its link (spec caldav-tasks "Learned order on a store link"; design D1 and D2 of
// store-order).

internal const val STORE_AISLE = "X-KOMBU-STORE-AISLE"
private val AISLE_VALUE = Regex("""([0-9]{1,9}) ([0-9]{1,15}) (.*\S.*)""")

/**
 * What a store link learned about one [category]: in how many [visits] it was ticked off, and the [sum] of its
 * places in them, a place being the number of other categories ticked off before it in the visit.
 */
public data class StoreAisle(val category: String, val visits: Int, val sum: Long) {
    init {
        require(visits >= 0 && sum >= 0) { "Counts must not be negative: $visits, $sum" }
    }

    /** The category in lower case, so that `Kühlregal` and `kühlregal` are one. */
    public val key: String get() = keyOf(category)

    /** The average place, or `null` without visits. */
    public val averagePlace: Double? get() = if (visits > 0) sum.toDouble() / visits else null

    internal fun plus(visits: Int, sum: Long): StoreAisle = copy(visits = this.visits + visits, sum = this.sum + sum)

    internal fun toProperty(): XProperty = XProperty(STORE_AISLE, "$visits $sum $category")

    internal companion object {
        fun keyOf(category: String): String = category.trim().lowercase(Locale.ROOT)

        /** The aisle a value `<visits> <sum> <category>` describes, or `null` when it does not fit. */
        fun parse(value: String?): StoreAisle? {
            val match = value?.let(AISLE_VALUE::matchEntire) ?: return null
            val (visits, sum, category) = match.destructured
            return StoreAisle(category.trim(), visits.toInt(), sum.toLong()).takeIf { it.visits > 0 }
        }
    }
}

/**
 * The learned order of the store link, one [StoreAisle] per line of `X-KOMBU-STORE-AISLE` that Kombu can read; lines
 * that do not fit are left out here and stay unchanged in the task.
 */
public val VTodo.storeAisles: List<StoreAisle>
    get() = task.aisleLines().mapNotNull { StoreAisle.parse(it.value) }

/**
 * Notes one more visit in which [category] came at [place]: adds one visit and [place] to the line of the category,
 * compared ignoring case, or adds a line for it. Lines Kombu cannot read stay unchanged.
 */
public fun VTodo.addToAisle(category: String, place: Int) {
    val name = category.trim()
    require(name.isNotEmpty()) { "No category" }
    require(place >= 0) { "A place must not be negative: $place" }
    val key = StoreAisle.keyOf(name)
    change {
        val line = task.aisleLines().firstOrNull { StoreAisle.parse(it.value)?.key == key }
        val old = line?.let { StoreAisle.parse(it.value) } ?: StoreAisle(name, 0, 0)
        val aisle = old.plus(1, place.toLong())
        line?.let { task.remove<VToDo>(it) }
        task.add<VToDo>(aisle.toProperty())
    }
}

/**
 * Moves what was learned about [from], compared ignoring case, to [to], adding it to a line [to] already has, or drops
 * it when [to] is `null` (spec store-order "Renaming a category keeps its learned place"). Returns whether the task
 * had a line for [from]; without one nothing changes. Lines Kombu cannot read stay unchanged.
 */
public fun VTodo.renameAisle(from: String, to: String?): Boolean {
    val key = StoreAisle.keyOf(from)
    val moved = task.aisleLines().filter { StoreAisle.parse(it.value)?.key == key }
    if (moved.isEmpty()) return false
    val name = to?.trim()?.takeIf { it.isNotEmpty() }
    change {
        moved.forEach { task.remove<VToDo>(it) }
        if (name != null) {
            val target = StoreAisle.keyOf(name)
            val existing = task.aisleLines().firstOrNull { StoreAisle.parse(it.value)?.key == target }
            val aisle = (listOfNotNull(existing) + moved)
                .mapNotNull { StoreAisle.parse(it.value) }
                .fold(StoreAisle(name, 0, 0)) { total, line -> total.plus(line.visits, line.sum) }
            existing?.let { task.remove<VToDo>(it) }
            task.add<VToDo>(aisle.toProperty())
        }
    }
    return true
}

private fun VToDo.aisleLines(): List<Property> = getProperties<Property>(STORE_AISLE)

/** The visits and sums per category key of [aisles], with the spelling of the first line of each. */
private fun totals(aisles: List<StoreAisle>): Map<String, StoreAisle> = aisles
    .groupBy { it.key }
    .mapValues { (_, lines) -> lines.drop(1).fold(lines.first()) { total, line -> total.plus(line.visits, line.sum) } }

/**
 * Gives [target] the server's learned order plus what [local] added since [base] (design D2 of store-order): per
 * category, the device's visits and sum minus the base's, never below zero, added to the server's. A category the
 * base has and [local] no longer has, as after a rename, is dropped from the server's lines too. Lines Kombu cannot
 * read come from [server] only.
 */
internal fun mergeAisles(target: VToDo, base: VTodo?, local: VTodo, server: VTodo) {
    val before = totals(base?.storeAisles.orEmpty())
    val current = totals(local.storeAisles)
    val removed = before.keys - current.keys
    val added = current.mapNotNull { (key, now) ->
        val then = before[key]
        val visits = (now.visits - (then?.visits ?: 0)).coerceAtLeast(0)
        val sum = (now.sum - (then?.sum ?: 0)).coerceAtLeast(0)
        if (visits == 0 && sum == 0L) null else key to StoreAisle(now.category, visits, sum)
    }.toMap(LinkedHashMap())
    val lines = server.task.aisleLines().filterNot { StoreAisle.parse(it.value)?.key in removed }.map { line ->
        val aisle = StoreAisle.parse(line.value)
        val extra = aisle?.let { added.remove(it.key) }
        if (aisle != null && extra != null) aisle.plus(extra.visits, extra.sum).toProperty() else line.copy()
    } + added.values.filter { it.visits > 0 }.map(StoreAisle::toProperty)
    target.removeAll<VToDo>(STORE_AISLE)
    lines.forEach { target.add<VToDo>(it) }
}
