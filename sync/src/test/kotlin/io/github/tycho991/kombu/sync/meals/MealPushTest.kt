package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.RecipeId
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 3.2 of meal-plan: pending meal changes are uploaded, guarded and merged (design D6 and D7). */
class MealPushTest : MealSyncTestBase() {
    private suspend fun suppe(): Pair<String, LocalMeal> {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-11T18:30"))
        sync()
        return path to checkNotNull(store.meal("Linsensuppe"))
    }

    @Test
    fun everyPendingChangeIsUploadedWhenTheNetworkReturns() = runTest {
        val (path, plan) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-11T18:30"))
        sync()
        server.drop()
        created(plan, path, "dal", "Dal", "2026-12-03T12:30")
        created(plan, path, "curry", "Curry", "2026-12-04T18:30")
        edit(checkNotNull(store.meal("Linsensuppe"))) { setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00")) }
        sync()
        server.heal()

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(3, requests.count { it.startsWith("PUT") })
        assertTrue(store.all.all { it.state == TaskState.SYNCED })
        assertEquals(at("2026-12-12T18:30").toInstant(), onServer(path, "suppe")?.times(berlin)?.start)
        assertEquals("Dal", onServer(path, "dal")?.summary)
        assertEquals(etagOnServer(path, "curry"), store.meal("Curry")?.baseEtag)
    }

    @Test
    fun servingsHereAndAMoveThereBothSurvive() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        elsewhere(path, "suppe") { setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00")) }

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        val merged = checkNotNull(onServer(path, "suppe"))
        assertEquals(6, merged.servings)
        assertEquals(at("2026-12-12T18:30").toInstant(), merged.times(berlin)?.start)
        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.SYNCED to null, stored.state to stored.conflict)
        assertEquals(etagOnServer(path, "suppe"), stored.baseEtag)
    }

    @Test
    fun differentServingsBecomeAConflictAndNothingIsUploaded() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(2, "2 Portionen") }
        val etag = elsewhere(path, "suppe") { setServings(6, "6 Portionen") }

        sync()

        val stored = checkNotNull(store.byHref(href(path, "suppe")))
        assertEquals(TaskState.CONFLICT to TaskConflict.BOTH_CHANGED, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
        assertEquals(6, onServer(path, "suppe")?.servings)
    }

    @Test
    fun theSameChangeOnBothSidesIsAdopted() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        elsewhere(path, "suppe") { setServings(6, "6 Portionen") }

        val (_, requests) = sync()

        assertEquals(1, requests.count { it.startsWith("PUT") })
        assertEquals(TaskState.SYNCED, store.meal("Linsensuppe")?.state)
        assertEquals(etagOnServer(path, "suppe"), store.meal("Linsensuppe")?.baseEtag)
    }

    @Test
    fun aReminderSurvivesAMove() = runTest {
        val (path, _) = plan()
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:Kochen\r\nTRIGGER:-PT30M\r\nEND:VALARM\r\n"
        server.putObject(
            path,
            "grill.ics",
            ics("grill", "Grillen", "2026-12-05T17:00").replace("END:VEVENT", alarm + "END:VEVENT"),
        )
        sync()
        edit(checkNotNull(store.meal("Grillen"))) { setTime(at("2026-12-06T17:00"), at("2026-12-06T17:30")) }

        sync()

        val ics = server.stored.getValue(path).objects.getValue("grill.ics").ics
        assertTrue(ics.contains("TRIGGER:-PT30M"))
        assertEquals(at("2026-12-06T17:00").toInstant(), onServer(path, "grill")?.times(berlin)?.start)
    }

    @Test
    fun aMealRenamedDuringItsFirstUploadIsUploadedAgainWithoutConflict() = runTest {
        val (path, plan) = plan()
        created(plan, path, "suppe", "Suppe", "2026-12-11T18:30")
        rewrite = { request, response ->
            if (isPut(request)) store.meal("Suppe")?.let { edit(it) { summary = "Linsensuppe" } }
            response
        }

        sync()

        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.SYNCED, stored.state)
        assertEquals("Linsensuppe", onServer(path, "suppe")?.summary)
    }

    @Test
    fun aMealRemovedDuringItsFirstUploadIsDeletedOnTheServer() = runTest {
        val (path, plan) = plan()
        created(plan, path, "suppe", "Suppe", "2026-12-11T18:30")
        rewrite = { request, response ->
            if (isPut(request)) store.meal("Suppe")?.let { store.drop(it) }
            response
        }

        sync()

        assertNull(onServer(path, "suppe"))
        assertTrue(store.all.isEmpty())
    }

    @Test
    fun aCalendarSharedReadOnlyKeepsTheMovePendingAndRefused() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00")) }
        server.fail(403) { isPut(it) }

        sync()

        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.CHANGED, stored.state)
        assertEquals(TaskUploadError.READ_ONLY, stored.uploadError)
        assertEquals(false, store.current?.writable)
        assertEquals(at("2026-12-11T18:30").toInstant(), onServer(path, "suppe")?.times(berlin)?.start)
    }

    @Test
    fun aCalendarTheServerListsAsReadOnlyIsNotWrittenTo() = runTest {
        val (path, plan) = plan(writable = false)
        created(plan, path, "dal", "Dal", "2026-12-03T12:30")

        val (_, requests) = sync()

        assertTrue(requests.none { it.startsWith("PUT") })
        assertEquals(TaskUploadError.READ_ONLY, store.meal("Dal")?.uploadError)
        assertEquals(TaskState.CREATED, store.meal("Dal")?.state)
    }

    @Test
    fun theNetworkLostDuringThePushLeavesEveryMealWholeOrAsItWas() = runTest {
        val (path, plan) = plan()
        created(plan, path, "dal", "Dal", "2026-12-03T12:30")
        created(plan, path, "curry", "Curry", "2026-12-04T18:30")
        server.drop { isPut(it) && it.url.encodedPath.endsWith("curry.ics") }

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.Offline), result)
        assertEquals(TaskState.SYNCED, store.meal("Dal")?.state)
        assertEquals(TaskState.CREATED, store.meal("Curry")?.state)
        server.heal()
        sync()
        assertEquals("Curry", onServer(path, "curry")?.summary)
        assertEquals(TaskState.SYNCED, store.meal("Curry")?.state)
    }

    @Test
    fun aChangeWhoseAnswerWasLostIsAdopted() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        // The server stored the change, but its answer never arrived.
        server.putObject(path, "suppe.ics", checkNotNull(store.meal("Linsensuppe")?.local))

        val (_, requests) = sync()

        assertEquals(1, requests.count { it.startsWith("PUT") })
        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "suppe"), stored.state to stored.baseEtag)
    }

    @Test
    fun aCreateWhoseAnswerWasLostIsAdopted() = runTest {
        val (path, plan) = plan()
        val sent = created(plan, path, "dal", "Dal", "2026-12-03T12:30")
        server.putObject(path, "dal.ics", checkNotNull(sent.local))

        sync()

        val stored = checkNotNull(store.meal("Dal"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "dal"), stored.state to stored.baseEtag)
        assertEquals(1, server.stored.getValue(path).objects.size)
    }

    @Test
    fun aCreateAtATakenAddressWithOtherContentIsAConflict() = runTest {
        val (path, plan) = plan()
        created(plan, path, "dal", "Dal", "2026-12-03T12:30")
        var etag = ""
        store.duringPush = { etag = server.putObject(path, "dal.ics", ics("dal", "Curry", "2026-12-03T12:30")) }

        sync()

        val stored = checkNotNull(store.byHref(href(path, "dal")))
        assertEquals(TaskState.CONFLICT to TaskConflict.BOTH_CHANGED, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
    }

    @Test
    fun aWriteAnsweredWithoutETagReadsTheServerVersion() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        rewrite = { request, response ->
            if (isPut(request)) response.newBuilder().removeHeader("ETag").build() else response
        }

        sync()

        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "suppe"), stored.state to stored.baseEtag)
    }

    @Test
    fun aMealChangedHereAndGoneDuringThePushIsAConflict() = runTest {
        val (_, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        server.fail(404) { isPut(it) }

        sync()

        val stored = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.CONFLICT to TaskConflict.DELETED_ON_SERVER, stored.state to stored.conflict)
    }

    @Test
    fun aServerThatMovesAgainDuringTheMergeKeepsTheMergedChangePending() = runTest {
        val (path, meal) = suppe()
        edit(meal) { setServings(6, "6 Portionen") }
        elsewhere(path, "suppe") { summary = "Rote Linsensuppe" }
        var puts = 0
        rewrite = { request, response ->
            if (isPut(request) && ++puts == 2) {
                elsewhere(path, "suppe") { setTime(at("2026-12-12T18:30"), at("2026-12-12T19:00")) }
                response.newBuilder().code(412).removeHeader("ETag").build()
            } else {
                response
            }
        }

        sync()
        assertEquals(TaskState.CHANGED, store.meal("Rote Linsensuppe")?.state)
        rewrite = { _, response -> response }
        sync()

        val merged = checkNotNull(onServer(path, "suppe"))
        assertEquals("Rote Linsensuppe" to 6, merged.summary to merged.servings)
        assertEquals(at("2026-12-12T18:30").toInstant(), merged.times(berlin)?.start)
        assertEquals(TaskState.SYNCED, store.meal("Rote Linsensuppe")?.state)
    }

    @Test
    fun removingDeletesTheEvent() = runTest {
        val (path, meal) = suppe()
        remove(meal)

        sync()

        assertNull(onServer(path, "suppe"))
        assertTrue(store.all.isEmpty())
    }

    @Test
    fun removingWaitsForAServerThatChangedTheMeal() = runTest {
        val (path, meal) = suppe()
        remove(meal)
        val etag = elsewhere(path, "suppe") { setServings(6, "6 Portionen") }

        sync()

        val stored = checkNotNull(store.byHref(href(path, "suppe")))
        assertEquals(TaskState.CONFLICT to TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
        assertEquals(6, onServer(path, "suppe")?.servings)
    }

    @Test
    fun aRemovalMeetingTheSameContentUnderANewETagDeletesIt() = runTest {
        val (path, meal) = suppe()
        remove(meal)
        server.putObject(path, "suppe.ics", checkNotNull(meal.base))

        sync()

        assertNull(onServer(path, "suppe"))
        assertTrue(store.all.isEmpty())
    }

    @Test
    fun aRemovalRefusedAfterTheNewETagKeepsTheMealAndMarksTheCalendarReadOnly() = runTest {
        val (path, meal) = suppe()
        remove(meal)
        server.putObject(path, "suppe.ics", checkNotNull(meal.base))
        // The first DELETE meets the new ETag; the account loses write access before the second.
        rewrite = { request, response ->
            if (request.method == "DELETE") server.fail(403) { it.method == "DELETE" }
            response
        }

        sync()

        assertEquals("Linsensuppe", onServer(path, "suppe")?.summary)
        assertEquals(TaskState.DELETED, store.byHref(href(path, "suppe"))?.state)
        assertEquals(false, store.current?.writable)
    }

    @Test
    fun aRemovalOfAMealGoneDuringThePushIsDone() = runTest {
        val (_, meal) = suppe()
        remove(meal)
        server.fail(404) { it.method == "DELETE" }

        sync()

        assertTrue(store.all.isEmpty())
    }

    @Test
    fun aMealAddedAndRemovedOfflineSendsNothing() = runTest {
        val (path, plan) = plan()
        val reste = created(plan, path, "reste", "Reste", "2026-12-03T12:30")
        store.edit(reste, reste.copy(state = TaskState.DELETED))

        val (_, requests) = sync()

        assertTrue(requests.none { it.startsWith("PUT") || it.startsWith("DELETE") })
        assertTrue(store.all.isEmpty())
    }

    @Test
    fun aMealWaitsForItsRecipesCookbookId() = runTest {
        val (path, plan) = plan()
        created(plan, path, "dal", "Dal", "2026-12-03T12:30", recipe = 41)

        val (_, requests) = sync()

        assertTrue(requests.none { it.startsWith("PUT") })
        assertEquals(TaskState.CREATED, store.meal("Dal")?.state)

        recipes[41] = RecipeId.Known("77")
        sync()

        val uploaded = checkNotNull(onServer(path, "dal"))
        assertEquals("77", uploaded.recipe(baseUrl))
        val stored = checkNotNull(store.meal("Dal"))
        assertEquals(TaskState.SYNCED, stored.state)
        assertNull(stored.pendingRecipeLocalId)
    }

    @Test
    fun aMealWhoseRecipeWasRemovedBeforeItsUploadKeepsItsTitle() = runTest {
        val (path, plan) = plan()
        created(plan, path, "dal", "Dal", "2026-12-03T12:30", recipe = 41)
        recipes[41] = RecipeId.Gone

        sync()

        val uploaded = checkNotNull(onServer(path, "dal"))
        assertEquals("Dal", uploaded.summary)
        assertNull(uploaded.recipe(baseUrl))
    }

    @Test
    fun aChangeMadeDuringTheRunIsUploadedInTheSameRun() = runTest {
        val (path, meal) = suppe()
        store.duringPush = { edit(meal) { setServings(3, "3 Portionen") } }

        sync()

        assertEquals(3, onServer(path, "suppe")?.servings)
        assertEquals(TaskState.SYNCED, store.meal("Linsensuppe")?.state)
    }

    @Test
    fun rejectedCredentialsStopTheSyncAndAreRemembered() = runTest {
        val (_, meal) = suppe()
        edit(meal) { setServings(3, "3 Portionen") }
        server.fail(401)

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.CredentialsRejected), result)
        assertTrue(credentialsState.rejected)
        assertEquals(TaskState.CHANGED, store.meal("Linsensuppe")?.state)
        server.heal()
        val (again, requests) = sync()
        assertEquals(SyncResult.Failed(SyncProblem.CredentialsRejected), again)
        assertTrue(requests.isEmpty())
    }
}
