package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.caldavclient.EventResource
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.SlotTimesLine
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.orAbort
import io.github.tycho991.kombu.sync.tasks.key

/**
 * Downloads the server's events of the synced period (design D6 of meal-plan, pull). The calendar's name, color,
 * description, slot times and write access are always refreshed; its events are listed only when the change tag or
 * the period moved. Meals with pending local changes are left to the push, which merges them, except where the
 * server deleted them. The change tag and period are stored only after all fetches succeeded, so an interrupted pull
 * is redone.
 */
internal class MealPullStep(private val session: MealSession, private val period: Period) {
    private val client = session.client
    private val store = session.store
    private val credentials = session.credentials

    suspend fun run() {
        val calendar = store.calendar() ?: return
        val server = client.calendars(credentials).orAbort().firstOrNull { it.href.key() == calendar.href }
        if (server == null) gone(calendar) else pull(calendar, server)
    }

    /** The calendar is no longer among the account's calendars (spec meal-sync, "Refused writes to the plan"). */
    private suspend fun gone(calendar: PlanCalendar) {
        // Forgetting the change tag lists the events again should the calendar come back unchanged.
        val gone = calendar.copy(state = PlanState.GONE, ctag = null, syncedFrom = null)
        if (gone != calendar) store.replaceCalendar(calendar, gone)
        store.meals(calendar.localId).filter { it.state == TaskState.SYNCED }.forEach { store.remove(it) }
    }

    private suspend fun pull(calendar: PlanCalendar, server: EventCalendar) {
        val refreshed = calendar.copy(
            name = server.name,
            color = server.color,
            description = server.description,
            writable = server.writable,
            owned = server.owned,
            state = PlanState.ACTIVE,
            slots = SlotTimesLine.read(server.description),
            ownerName = server.ownerName,
            sharedByMe = server.sharedByMe,
        )
        val current = refreshed.takeIf { it == calendar || store.replaceCalendar(calendar, it) } ?: return
        val from = period.from.toEpochMilli()
        if (server.ctag != null && server.ctag == current.ctag && current.syncedFrom == from) return
        val entries = client.eventEntries(credentials, server, period.from, period.to).orAbort()
            .associate { it.href.key() to it.etag }
        val rows = store.meals(current.localId).associateBy { it.href }
        missing(current, rows.values.filter { it.href !in entries })
        val wanted = entries.filter { (href, etag) -> needsFetch(rows[href], etag) }.keys
        session.fetch(current, wanted).forEach { fetched(current, rows[it.href.key()], it) }
        store.replaceCalendar(current, current.copy(ctag = server.ctag, syncedFrom = from))
    }

    private fun needsFetch(row: LocalMeal?, etag: String): Boolean = when (row?.state) {
        null -> true
        TaskState.SYNCED -> row.baseEtag != etag
        TaskState.CONFLICT -> row.serverEtag != etag
        else -> false
    }

    /**
     * Meals the listing no longer contains. Without pending work they are gone or have left the period, so they are
     * removed. The others are fetched by address first: an event another member moved out of the period still
     * exists and is merged by the push, and only a missing event counts as deleted on the server.
     */
    private suspend fun missing(calendar: PlanCalendar, rows: List<LocalMeal>) {
        rows.filter { it.state == TaskState.SYNCED }.forEach { store.remove(it) }
        val pending = rows.filter { it.state != TaskState.SYNCED && it.state != TaskState.CREATED }
        val found = session.fetch(calendar, pending.map { it.href }).associateBy { it.href.key() }
        pending.forEach { row ->
            val server = found[row.href]
            when {
                server == null -> deletedOnServer(row)
                row.state == TaskState.CONFLICT -> conflictUpdate(row, server)
            }
        }
    }

    private suspend fun deletedOnServer(row: LocalMeal) {
        when (row.state) {
            TaskState.DELETED -> store.remove(row)

            TaskState.CHANGED -> store.replace(
                row,
                row.copy(state = TaskState.CONFLICT, conflict = TaskConflict.DELETED_ON_SERVER),
            )

            TaskState.CONFLICT -> if (row.server != null) store.replace(row, row.copy(server = null, serverEtag = null))

            TaskState.SYNCED, TaskState.CREATED -> Unit
        }
    }

    private suspend fun conflictUpdate(row: LocalMeal, server: EventResource) {
        if (row.serverEtag != server.etag) store.replace(row, row.copy(server = server.ics, serverEtag = server.etag))
    }

    private suspend fun fetched(calendar: PlanCalendar, row: LocalMeal?, resource: EventResource) {
        when (row?.state) {
            null -> store.insert(
                LocalMeal(
                    calendarId = calendar.localId,
                    href = resource.href.key(),
                    base = resource.ics,
                    baseEtag = resource.etag,
                    state = TaskState.SYNCED,
                ),
            )

            TaskState.SYNCED -> store.replace(row, row.copy(base = resource.ics, baseEtag = resource.etag))

            TaskState.CONFLICT -> conflictUpdate(row, resource)

            else -> Unit
        }
    }
}
