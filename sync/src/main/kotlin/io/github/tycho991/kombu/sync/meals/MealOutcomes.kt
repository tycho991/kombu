package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.EventMergeResult
import io.github.tycho991.kombu.caldavclient.EventResource
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/** The store writes that end a meal's push (design D6 of meal-plan); each is one compare-and-set write. */
internal class MealOutcomes(private val session: MealSession) {
    private val store = session.store

    /** Stores what was [sent] as the synced version; without an ETag in the answer, the server's version is read. */
    suspend fun settle(calendar: PlanCalendar, meal: LocalMeal, sent: String, etag: String?) {
        val server = if (etag == null) session.fetchOne(calendar, meal.href) else null
        rebase(meal, server?.ics ?: sent, server?.etag ?: etag)
    }

    /** The server already holds what Kombu meant to write, for example after a lost answer. */
    suspend fun adopt(meal: LocalMeal, server: EventResource) {
        rebase(meal, server.ics, server.etag)
    }

    /**
     * Makes [base] the synced version of [meal]. The user may have changed the meal during the upload: then the newer
     * change stays pending on top of it, and a meal removed meanwhile is deleted on the server next.
     */
    private suspend fun rebase(meal: LocalMeal, base: String, baseEtag: String?) {
        var row: LocalMeal? = meal
        repeat(MAX_ATTEMPTS) {
            val current = row
            if (current == null) {
                val removed = synced(meal).copy(localId = 0, state = TaskState.DELETED)
                store.insert(removed.copy(base = base, baseEtag = baseEtag))
                return
            }
            val updated = if (current == meal) {
                synced(meal).copy(base = base, baseEtag = baseEtag)
            } else {
                val state = if (current.state == TaskState.DELETED) TaskState.DELETED else TaskState.CHANGED
                current.copy(base = base, baseEtag = baseEtag, state = state, uploadError = null)
            }
            if (store.replace(current, updated)) return
            row = store.meals(meal.calendarId).firstOrNull { it.localId == meal.localId }
        }
    }

    /** Both sides changed the meal in ways that collide. */
    suspend fun bothChanged(meal: LocalMeal, server: EventResource) {
        conflict(meal, TaskConflict.BOTH_CHANGED, server)
    }

    /** The server changed a meal removed here. */
    suspend fun changedOnServer(meal: LocalMeal, server: EventResource) {
        conflict(meal, TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, server)
    }

    /** The server deleted a meal changed here. */
    suspend fun deletedOnServer(meal: LocalMeal) {
        store.replace(meal, meal.copy(state = TaskState.CONFLICT, conflict = TaskConflict.DELETED_ON_SERVER))
    }

    /** The server moved again during a merge: the merged text stays pending on top of what it merged with. */
    suspend fun mergedPending(meal: LocalMeal, server: EventResource, merged: String) {
        store.replace(meal, meal.copy(base = server.ics, baseEtag = server.etag, local = merged))
    }

    /** Marks the change as refused and the calendar as read-only; returns the new calendar. */
    suspend fun readOnly(calendar: PlanCalendar, meal: LocalMeal): PlanCalendar {
        store.replace(meal, meal.copy(uploadError = TaskUploadError.READ_ONLY))
        val updated = calendar.copy(writable = false)
        store.replaceCalendar(calendar, updated)
        return updated
    }

    private suspend fun conflict(meal: LocalMeal, kind: TaskConflict, server: EventResource) {
        store.replace(
            meal,
            meal.copy(state = TaskState.CONFLICT, conflict = kind, server = server.ics, serverEtag = server.etag),
        )
    }

    private fun synced(meal: LocalMeal): LocalMeal = meal.copy(
        local = null,
        state = TaskState.SYNCED,
        conflict = null,
        server = null,
        serverEtag = null,
        uploadError = null,
    )

    companion object {
        private const val MAX_ATTEMPTS = 3

        /** Whether two iCalendar texts hold the same meal content (design D7 of meal-plan). */
        fun same(left: String, right: String): Boolean {
            val a = VEvent.parse(left)
            val b = VEvent.parse(right)
            return a != null && b != null && a.sameContent(b)
        }

        /** The text of [local] merged with [server] on top of [base], or `null` for a collision. */
        fun merged(base: String?, local: String, server: String): String? {
            val mine = VEvent.parse(local)
            val theirs = VEvent.parse(server)
            val result = if (mine != null && theirs != null) {
                VEvent.merge(base?.let { VEvent.parse(it) }, mine, theirs)
            } else {
                null
            }
            return (result as? EventMergeResult.Merged)?.event?.toIcs()
        }
    }
}
