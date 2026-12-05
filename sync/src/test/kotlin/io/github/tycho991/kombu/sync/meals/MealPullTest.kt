package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.data.meals.PlanState
import io.github.tycho991.kombu.data.meals.SlotTimes
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

/** Task 3.1 of meal-plan: the server's events of the synced period are downloaded (design D6). */
class MealPullTest : MealSyncTestBase() {
    @Test
    fun anotherMemberPlansAMeal() = runTest {
        val (path, plan) = plan()
        val etag = server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        val suppe = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.SYNCED, suppe.state)
        assertEquals(etag, suppe.baseEtag)
        assertEquals(plan.localId, suppe.calendarId)
        assertEquals(href(path, "suppe"), suppe.href)
        assertTrue(requests.none { it.startsWith("PUT") })
        assertEquals(now.toEpochMilli(), store.lastSuccessAt)
    }

    @Test
    fun anUnchangedCalendarIsNotDownloadedAgainOnTheSameDay() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        now = Instant.parse("2026-12-02T20:00:00Z")

        val (_, requests) = sync()

        assertTrue(requests.none { it.startsWith(REPORT) })
    }

    @Test
    fun aNewWeekMovesThePeriodAndListsAgain() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        // Monday 2026-12-07, 00:30 in Berlin: the period moves by one week although the calendar did not change.
        now = Instant.parse("2026-12-06T23:30:00Z")

        val (_, requests) = sync()

        assertTrue(requests.any { it.startsWith(REPORT) })
        assertEquals(
            Instant.parse("2026-10-11T22:00:00Z").toEpochMilli(),
            store.current?.syncedFrom,
        )
    }

    @Test
    fun oldMealsLeaveTheDeviceAndStayOnTheServer() = runTest {
        val (path, _) = plan()
        // 2026-10-06 is in the week of 2026-10-05, the first week of the period.
        server.putObject(path, "alt.ics", ics("alt", "Kürbissuppe", "2026-10-06T18:30"))
        sync()
        assertNotNull(store.meal("Kürbissuppe"))

        // Nine weeks later the meal lies before the period.
        now = Instant.parse("2026-12-09T10:00:00Z")
        sync()

        assertNull(store.meal("Kürbissuppe"))
        assertNotNull(onServer(path, "alt"))
    }

    @Test
    fun mealsFarAheadAreNotDownloaded() = runTest {
        val (path, _) = plan()
        server.putObject(path, "fern.ics", ics("fern", "Spargel", "2027-06-29T18:30"))
        server.putObject(path, "nah.ics", ics("nah", "Dal", "2027-05-28T18:30"))

        sync()

        assertNull(store.meal("Spargel"))
        assertNotNull(store.meal("Dal"))
    }

    @Test
    fun aSyncedPlanIsReadableOffline() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        server.putObject(path, "dal.ics", ics("dal", "Dal", "2026-12-05T12:30"))
        sync()
        server.drop()

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.Offline), result)
        assertNotNull(store.meal("Linsensuppe"))
        assertNotNull(store.meal("Dal"))
        assertEquals(SyncProblem.Offline, store.problem)
    }

    @Test
    fun aMealChangedOnTheServerIsUpdated() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        val etag = elsewhere(path, "suppe") { setTime(at("2026-12-05T18:30"), at("2026-12-05T19:00")) }

        sync()

        val suppe = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(etag, suppe.baseEtag)
        assertEquals(at("2026-12-05T18:30").toInstant(), startOf(suppe))
    }

    @Test
    fun aMealRemovedElsewhereLeavesTheDevice() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        server.removeObject(path, "suppe.ics")

        sync()

        assertNull(store.meal("Linsensuppe"))
    }

    @Test
    fun removedElsewhereAndChangedHereBecomesAConflict() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        edit(checkNotNull(store.meal("Linsensuppe"))) { setServings(6, "6 Portionen") }
        server.removeObject(path, "suppe.ics")

        val (_, requests) = sync()

        val suppe = checkNotNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.CONFLICT to TaskConflict.DELETED_ON_SERVER, suppe.state to suppe.conflict)
        assertTrue(requests.none { it.startsWith("PUT") })
        assertNull(onServer(path, "suppe"))
    }

    @Test
    fun aPendingMealMovedOutOfThePeriodElsewhereIsMergedNotLost() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        edit(checkNotNull(store.meal("Linsensuppe"))) { setServings(6, "6 Portionen") }
        elsewhere(path, "suppe") { setTime(at("2027-07-02T18:30"), at("2027-07-02T19:00")) }

        sync()

        val merged = checkNotNull(onServer(path, "suppe"))
        assertEquals(6, merged.servings)
        assertEquals(at("2027-07-02T18:30").toInstant(), merged.times(berlin)?.start)
        assertEquals(TaskState.SYNCED, store.meal("Linsensuppe")?.state)
    }

    @Test
    fun aRemovalOfAMealGoneElsewhereIsDone() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        remove(checkNotNull(store.meal("Linsensuppe")))
        server.removeObject(path, "suppe.ics")

        val (_, requests) = sync()

        assertTrue(store.all.isEmpty())
        assertTrue(requests.none { it.startsWith("DELETE") })
    }

    @Test
    fun aConflictKeepsTheServerVersionUpToDate() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        edit(checkNotNull(store.meal("Linsensuppe"))) { setServings(2, "2 Portionen") }
        elsewhere(path, "suppe") { setServings(6, "6 Portionen") }
        sync()
        val etag = elsewhere(path, "suppe") { setServings(8, "8 Portionen") }

        sync()

        val suppe = checkNotNull(store.byHref(href(path, "suppe")))
        assertEquals(TaskState.CONFLICT, suppe.state)
        assertEquals(etag, suppe.serverEtag)
        // The conflict stays when its event leaves the listing, and loses its server version once it is gone.
        elsewhere(path, "suppe") { setTime(at("2027-07-02T18:30"), at("2027-07-02T19:00")) }
        sync()
        assertNotNull(store.byHref(href(path, "suppe"))?.server)
        server.removeObject(path, "suppe.ics")
        sync()
        assertEquals(TaskState.CONFLICT, store.byHref(href(path, "suppe"))?.state)
        assertNull(store.byHref(href(path, "suppe"))?.server)
    }

    @Test
    fun timesSetByAnotherMemberArrive() = runTest {
        val (path, _) = plan()
        sync()
        server.stored.getValue(path).description = "Kombu meal times: 07:30, 12:00, 19:00"

        sync()

        val expected = SlotTimes(LocalTime.of(7, 30), LocalTime.of(12, 0), LocalTime.of(19, 0))
        assertEquals(expected, store.current?.slots)
        assertEquals("Kombu meal times: 07:30, 12:00, 19:00", store.current?.description)
    }

    @Test
    fun aCalendarNoLongerSharedIsMarkedGoneAndKeepsPendingWork() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        server.putObject(path, "dal.ics", ics("dal", "Dal", "2026-12-05T12:30"))
        sync()
        edit(checkNotNull(store.meal("Dal"))) { setServings(3, "3 Portionen") }
        server.removeCollection(path)

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(PlanState.GONE, store.current?.state)
        assertNull(store.meal("Linsensuppe"))
        assertEquals(TaskState.CHANGED, store.meal("Dal")?.state)
        assertTrue(requests.none { it.startsWith("PUT") })
    }

    @Test
    fun aCalendarThatComesBackUnchangedBringsItsMealsBack() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        server.unlisted += path
        sync()
        assertNull(store.meal("Linsensuppe"))

        server.unlisted -= path
        sync()

        // The calendar's change tag is the same as before it was gone, yet its events are listed again.
        assertEquals(PlanState.ACTIVE, store.current?.state)
        assertEquals(TaskState.SYNCED, store.meal("Linsensuppe")?.state)
    }

    @Test
    fun noPlanCalendarMeansNoRequest() = runTest {
        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertTrue(requests.isEmpty())
        assertEquals(now.toEpochMilli(), store.lastSuccessAt)
    }

    @Test
    fun nobodySignedInMeansNoRequestAndNoRecord() = runTest {
        plan()
        signedIn = false

        val (result, requests) = sync()

        assertEquals(SyncResult.NotSignedIn, result)
        assertTrue(requests.isEmpty())
        assertNull(store.lastSuccessAt)
    }
}
