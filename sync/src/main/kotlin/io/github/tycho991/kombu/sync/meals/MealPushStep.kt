package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.EventResource
import io.github.tycho991.kombu.caldavclient.Expected
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.caldavclient.WriteResult
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.RecipeId
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.sync.meals.MealOutcomes.Companion.merged
import io.github.tycho991.kombu.sync.meals.MealOutcomes.Companion.same
import io.github.tycho991.kombu.sync.orAbort
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Uploads pending meal changes of an active, writable plan calendar, oldest first (design D6 and D7 of meal-plan).
 * Every write is guarded by the ETag Kombu last synced; a server version that moved meanwhile is merged per unit or
 * becomes a conflict, never an overwrite. A meal planned for a recipe without Cookbook id waits until the recipe has
 * one. Each push method returns whether the calendar turned out read-only.
 */
internal class MealPushStep(private val session: MealSession) {
    private val client = session.client
    private val store = session.store
    private val credentials = session.credentials
    private val outcomes = MealOutcomes(session)

    suspend fun run() {
        var calendar = store.calendar()?.takeIf { it.state == PlanState.ACTIVE } ?: return
        store.pending().filter { it.calendarId == calendar.localId }.forEach { meal ->
            if (!calendar.writable) {
                // The pull found the calendar read-only: the change stays pending, marked, and is not sent.
                if (meal.uploadError == null) store.replace(meal, meal.copy(uploadError = TaskUploadError.READ_ONLY))
            } else {
                val ready = withRecipe(meal)
                if (ready != null && push(calendar, ready)) calendar = outcomes.readOnly(calendar, ready)
            }
        }
    }

    /**
     * [meal] ready for upload: with its recipe's link once the recipe has a Cookbook id, or as a meal without recipe
     * when the recipe was removed before its upload. `null` while the recipe waits for its id, or if the user changed
     * the meal meanwhile.
     */
    private suspend fun withRecipe(meal: LocalMeal): LocalMeal? {
        val recipe = meal.pendingRecipeLocalId?.takeIf { meal.state != TaskState.DELETED }
            ?: return meal
        val local = meal.local
        val updated = when (val id = session.recipeIds.of(recipe)) {
            RecipeId.Waiting -> null

            RecipeId.Gone -> meal.copy(pendingRecipeLocalId = null)

            is RecipeId.Known -> {
                val event = local?.let { VEvent.parse(it) }
                event?.setRecipe(id.remoteId, credentials.server.url)
                meal.copy(local = event?.toIcs() ?: local, pendingRecipeLocalId = null)
            }
        }
        return updated?.takeIf { store.replace(meal, it) }
    }

    private suspend fun push(calendar: PlanCalendar, meal: LocalMeal): Boolean = when (meal.state) {
        TaskState.CREATED -> create(calendar, meal)
        TaskState.CHANGED -> change(calendar, meal)
        TaskState.DELETED -> delete(calendar, meal)
        TaskState.SYNCED, TaskState.CONFLICT -> false
    }

    private suspend fun create(calendar: PlanCalendar, meal: LocalMeal): Boolean {
        val sent = checkNotNull(meal.local)
        return when (val result = put(meal, sent, Expected.New)) {
            is WriteResult.Written -> outcomes.settle(calendar, meal, sent, result.etag).let { false }

            WriteResult.Conflict -> {
                session.fetchOne(calendar, meal.href)?.let { server ->
                    if (same(server.ics, sent)) outcomes.adopt(meal, server) else outcomes.bothChanged(meal, server)
                }
                false
            }

            WriteResult.Gone -> false

            WriteResult.ReadOnly -> true
        }
    }

    private suspend fun change(calendar: PlanCalendar, meal: LocalMeal): Boolean {
        val sent = checkNotNull(meal.local)
        val etag = meal.baseEtag ?: return create(calendar, meal)
        return when (val result = put(meal, sent, Expected.Version(etag))) {
            is WriteResult.Written -> outcomes.settle(calendar, meal, sent, result.etag).let { false }
            WriteResult.Conflict -> merge(calendar, meal, sent)
            WriteResult.Gone -> outcomes.deletedOnServer(meal).let { false }
            WriteResult.ReadOnly -> true
        }
    }

    /** The server moved since the last sync: merge with its version, or keep both as a conflict (design D7). */
    private suspend fun merge(calendar: PlanCalendar, meal: LocalMeal, sent: String): Boolean {
        val server = session.fetchOne(calendar, meal.href)
        val ics = server?.let { merged(meal.base, sent, it.ics) }
        when {
            server == null -> outcomes.deletedOnServer(meal)
            same(server.ics, sent) -> outcomes.adopt(meal, server)
            ics == null -> outcomes.bothChanged(meal, server)
            else -> return putMerged(calendar, meal, server, ics)
        }
        return false
    }

    /** Uploads the merge once, guarded by the version it merged with; if that moved again, it stays pending. */
    private suspend fun putMerged(calendar: PlanCalendar, meal: LocalMeal, server: EventResource, ics: String) =
        when (val result = put(meal, ics, Expected.Version(server.etag))) {
            is WriteResult.Written -> outcomes.settle(calendar, meal, ics, result.etag).let { false }
            WriteResult.Conflict -> outcomes.mergedPending(meal, server, ics).let { false }
            WriteResult.Gone -> outcomes.deletedOnServer(meal).let { false }
            WriteResult.ReadOnly -> true
        }

    private suspend fun delete(calendar: PlanCalendar, meal: LocalMeal): Boolean {
        val etag = meal.baseEtag ?: return store.remove(meal).let { false }
        return when (deleteOnServer(meal, etag)) {
            is WriteResult.Written, WriteResult.Gone -> store.remove(meal).let { false }
            WriteResult.Conflict -> deleteMoved(calendar, meal)
            WriteResult.ReadOnly -> true
        }
    }

    /** The server's event moved since the last sync; returns whether the server refused the delete. */
    private suspend fun deleteMoved(calendar: PlanCalendar, meal: LocalMeal): Boolean {
        val server = session.fetchOne(calendar, meal.href)
        return when {
            server == null -> store.remove(meal).let { false }

            // Only the ETag moved, for example because the server rewrote the text: delete that version.
            meal.base?.let { same(server.ics, it) } == true -> when (deleteOnServer(meal, server.etag)) {
                is WriteResult.Written, WriteResult.Gone -> store.remove(meal).let { false }
                WriteResult.Conflict -> false
                WriteResult.ReadOnly -> true
            }

            else -> outcomes.changedOnServer(meal, server).let { false }
        }
    }

    private suspend fun put(meal: LocalMeal, ics: String, expected: Expected): WriteResult =
        client.putEvent(credentials, meal.href.toHttpUrl(), ics, expected).orAbort()

    private suspend fun deleteOnServer(meal: LocalMeal, etag: String): WriteResult =
        client.deleteEvent(credentials, meal.href.toHttpUrl(), etag).orAbort()
}
