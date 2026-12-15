package io.github.tycho991.kombu.caldavclient

import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.property.XProperty

// The store properties of a task (spec caldav-tasks "Store of a task" and "Store link entries"; design D2 and D3 of
// store-detection).

private const val STORE = "X-KOMBU-STORE"
private const val STORE_LINK = "X-KOMBU-STORE-LINK"
private const val STORE_RADIUS = "X-KOMBU-STORE-RADIUS"
private const val MARKER_VALUE = "1"
private val STORE_ID = Regex("(node|way|relation)/[1-9][0-9]*")

/**
 * The store of the task, the text of `X-KOMBU-STORE` when it is an OpenStreetMap identity such as `way/456`, else
 * `null`. Setting `null` removes the property; setting a value that is no such identity is refused.
 */
public var VTodo.storeId: String?
    get() = text(STORE)?.trim()?.takeIf(STORE_ID::matches)
    set(value) {
        require(value == null || STORE_ID.matches(value)) { "No store identity: $value" }
        change { set(STORE, value?.let { XProperty(STORE, it) }) }
    }

/**
 * Records the store [id] on the task with its name and address as [location] and its center as [position], the
 * three properties `X-KOMBU-STORE`, `LOCATION` and `GEO`.
 */
public fun VTodo.recordStore(id: String, location: String, position: GeoPosition) {
    storeId = id
    this.location = location
    geo = position
}

/**
 * Whether Kombu may record a store on the task: it has a readable `X-KOMBU-STORE`, or no `X-KOMBU-STORE`, `LOCATION`
 * and `GEO` at all. A location or position that another app wrote, or an unreadable store, is never overwritten.
 */
public val VTodo.storeRecordable: Boolean
    get() = if (text(STORE) != null) storeId != null else location == null && geo == null

/**
 * Removes the store from a task that has a readable `X-KOMBU-STORE`, together with its `LOCATION` and `GEO`. A task
 * without that property keeps its location and position, which another app may have written, and an unreadable
 * value stays with them.
 */
public fun VTodo.clearStore() {
    if (storeId == null) return
    change {
        set(STORE, null)
        set(Property.LOCATION, null)
        set(Property.GEO, null)
    }
}

/** Whether the task is a store link, marked by `X-KOMBU-STORE-LINK`; `false` removes the marker. */
public var VTodo.isStoreLink: Boolean
    get() = text(STORE_LINK) != null
    set(value) = change { set(STORE_LINK, if (value) XProperty(STORE_LINK, MARKER_VALUE) else null) }

/**
 * The radius of a store link in whole meters, the text of `X-KOMBU-STORE-RADIUS`; `null` when it is missing or no
 * positive number. Setting `null` removes the property.
 */
public var VTodo.storeRadius: Int?
    get() = text(STORE_RADIUS)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
    set(value) {
        require(value == null || value > 0) { "A radius must be positive: $value" }
        change { set(STORE_RADIUS, value?.let { XProperty(STORE_RADIUS, it.toString()) }) }
    }
