package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.caldavclient.DescriptionResult
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.StopResult
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime

/** Task 2.5 of meal-plan: choosing and creating the plan calendar, its slot times and the meal sync status. */
@RunWith(RobolectricTestRunner::class)
class PlanCalendarRepositoryTest {
    private val database = inMemoryDatabase()
    private var online = true
    private val descriptions = mutableListOf<Pair<String, String>>()
    private val created = mutableListOf<Pair<String, String?>>()

    private fun remote(name: String, owned: Boolean = true, description: String? = null) = EventCalendar(
        href = "https://cloud.example.org/remote.php/dav/calendars/alex/${name.lowercase()}/".toHttpUrl(),
        name = name,
        color = null,
        description = description,
        ctag = "c1",
        writable = true,
        owned = owned,
    )

    private val shared = remote("Plan", owned = false, description = "Kombu: 07:00, 12:00, 19:00")
    private val own = remote("Essensplan")

    private val api = object : PlanCalendarsApi {
        override suspend fun calendars(): NextcloudResult<List<EventCalendar>> =
            if (online) NextcloudResult.Success(listOf(own, shared)) else offline()

        override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> {
            if (!online) return offline()
            created += name to color
            return NextcloudResult.Success(remote(name))
        }

        override suspend fun setDescription(calendar: EventCalendar, text: String): NextcloudResult<DescriptionResult> =
            when {
                !online -> offline()

                !calendar.owned -> NextcloudResult.Success(DescriptionResult.NotOwner)

                else -> {
                    descriptions += calendar.href.toString() to text
                    NextcloudResult.Success(DescriptionResult.Written)
                }
            }

        private fun offline() = NextcloudResult.Failure(NextcloudError.Unreachable)
    }
    private val repository = PlanCalendarRepository(database, api)

    @After
    fun close() {
        database.close()
    }

    private suspend fun chosen(): PlanCalendar = checkNotNull(repository.calendar().first())

    private suspend fun pendingMeals(calendarId: Long, count: Int) {
        repeat(count) {
            val meal = syncedMeal(calendarId, "p$it", "Reste", "2026-12-04T12:30").copy(state = TaskState.CHANGED)
            database.mealDao().insert(meal.toEntity(berlin))
        }
    }

    @Test
    fun theAccountsCalendarsAreListedWithTheChosenOneMarked() = runTest {
        repository.choose(shared)

        val available = (repository.availableCalendars() as NextcloudResult.Success).value

        assertEquals(listOf(false, true), available.map { it.chosen })
    }

    @Test
    fun choosingASharedCalendarReadsItsSlotTimes() = runTest {
        val result = repository.choose(shared)

        val calendar = (result as ChooseResult.Chosen).calendar
        assertEquals(calendar, chosen())
        assertEquals(LocalTime.of(19, 0), calendar.slots.dinner)
        assertEquals(false, calendar.owned)
        assertEquals(ChooseResult.Chosen(calendar), repository.choose(shared))
    }

    @Test
    fun creatingACalendarWritesTheDefaultTimesAndUsesIt() = runTest {
        val result = repository.create("Essensplan", "#2E7D32", "Kombu meal times")

        val calendar = ((result as NextcloudResult.Success).value as ChooseResult.Chosen).calendar
        assertEquals(listOf("Essensplan" to "#2E7D32"), created)
        assertEquals("Kombu meal times: 08:00, 12:30, 18:30", calendar.description)
        assertEquals(listOf(calendar.href to "Kombu meal times: 08:00, 12:30, 18:30"), descriptions)
        assertEquals(SlotTimes.DEFAULT, calendar.slots)
        assertEquals(calendar, chosen())
    }

    @Test
    fun nothingIsChosenOrCreatedOffline() = runTest {
        online = false

        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), repository.availableCalendars())
        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), repository.create("Essensplan", null, "K"))
        assertNull(repository.calendar().first())
        assertTrue(created.isEmpty())
    }

    @Test
    fun changingThePlanCalendarWithPendingChangesAsksFirst() = runTest {
        val first = (repository.choose(own) as ChooseResult.Chosen).calendar
        pendingMeals(first.localId, 2)

        assertEquals(ChooseResult.NeedsConfirmation(2), repository.choose(shared))
        assertEquals(first, chosen())
        assertEquals(
            NextcloudResult.Success(ChooseResult.NeedsConfirmation(2)),
            repository.create("Neu", null, "K"),
        )
        assertTrue(created.isEmpty())
        assertEquals(StopResult.NeedsConfirmation(2), repository.stopUsing())

        val second = repository.choose(shared, confirmed = true)

        assertEquals(shared.href.toString(), (second as ChooseResult.Chosen).calendar.href)
        assertEquals(0, repository.unsyncedCount())
    }

    @Test
    fun stoppingWithoutPendingChangesRemovesTheCalendar() = runTest {
        repository.choose(own)

        assertEquals(StopResult.Stopped, repository.stopUsing())
        assertNull(repository.calendar().first())
    }

    @Test
    fun theOwnerChangesTheSlotTimesAndKeepsTheOtherText() = runTest {
        repository.choose(own.copy(description = "Unser Plan"))
        val later = SlotTimes(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(19, 0))

        assertEquals(SlotTimesResult.Saved, repository.setSlotTimes(later, "Kombu meal times"))

        assertEquals("Unser Plan\nKombu meal times: 08:00, 12:30, 19:00", descriptions.single().second)
        assertEquals(later, chosen().slots)
        assertEquals("Unser Plan\nKombu meal times: 08:00, 12:30, 19:00", chosen().description)
    }

    @Test
    fun textAnotherMemberWroteSinceTheLastSyncIsKept() = runTest {
        repository.choose(own.copy(description = "Unser Plan"))
        val api = object : PlanCalendarsApi by api {
            override suspend fun calendars() =
                NextcloudResult.Success(listOf(own.copy(description = "Unser Plan\nDienstags kocht Sam")))
        }

        PlanCalendarRepository(database, api).setSlotTimes(SlotTimes.DEFAULT, "Kombu meal times")

        val written = descriptions.single().second
        assertEquals("Unser Plan\nDienstags kocht Sam\nKombu meal times: 08:00, 12:30, 18:30", written)
        assertEquals(written, chosen().description)
    }

    @Test
    fun onlyTheOwnerChangesTheSlotTimesAndOnlyOnline() = runTest {
        val later = SlotTimes(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(19, 0))
        assertEquals(SlotTimesResult.NoCalendar, repository.setSlotTimes(later, "K"))
        repository.choose(shared)

        assertEquals(SlotTimesResult.NotOwner, repository.setSlotTimes(later, "K"))
        repository.choose(own)
        online = false
        assertEquals(SlotTimesResult.Failed(NextcloudError.Unreachable), repository.setSlotTimes(later, "K"))

        assertEquals(SlotTimes.DEFAULT, chosen().slots)
        assertTrue(descriptions.isEmpty())
    }

    @Test
    fun aServerThatSaysNotOwnerChangesNothing() = runTest {
        // The calendar was stored as owned, but the server's owner changed since.
        repository.choose(own)
        val api = object : PlanCalendarsApi by api {
            override suspend fun setDescription(calendar: EventCalendar, text: String) =
                NextcloudResult.Success(DescriptionResult.NotOwner)
        }

        val result = PlanCalendarRepository(database, api).setSlotTimes(SlotTimes.DEFAULT, "K")

        assertEquals(SlotTimesResult.NotOwner, result)
    }

    @Test
    fun aChangeThatBecomesPendingWhileCreatingIsAskedAboutAndTheNewCalendarWaits() = runTest {
        val current = (repository.choose(own) as ChooseResult.Chosen).calendar
        val api = object : PlanCalendarsApi by api {
            override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> {
                // A sync or an edit makes a meal pending while the server creates the calendar.
                pendingMeals(current.localId, 1)
                return api.createCalendar(name, color)
            }
        }

        val result = PlanCalendarRepository(database, api).create("Neu", null, "K")

        val asked = (result as NextcloudResult.Success).value as ChooseResult.NeedsConfirmation
        assertEquals(1, asked.count)
        assertEquals("Neu", asked.created?.name)
        assertEquals(own.href.toString(), chosen().href)
        assertEquals(1, repository.unsyncedCount())
    }

    @Test
    fun theStatusCountsThePlansMeals() = runTest {
        val calendar = (repository.choose(own) as ChooseResult.Chosen).calendar
        pendingMeals(calendar.localId, 1)
        val conflict = syncedMeal(calendar.localId, "k", "Dal", "2026-12-04T18:30")
            .copy(state = TaskState.CONFLICT, conflict = TaskConflict.BOTH_CHANGED)
        val refused = syncedMeal(calendar.localId, "r", "Curry", "2026-12-04T12:30")
            .copy(state = TaskState.CHANGED, uploadError = TaskUploadError.READ_ONLY)
        database.mealDao().insert(conflict.toEntity(berlin))
        database.mealDao().insert(refused.toEntity(berlin))
        RoomMealStore(database).recordProblem(SyncProblem.Offline)

        val status = repository.status().first()

        assertEquals(2, status.pending)
        assertEquals(1, status.conflicts)
        assertEquals(1, status.refused)
        assertEquals(SyncProblem.Offline, status.problem)
        assertEquals(calendar, status.calendar)
        assertEquals(3, repository.unsyncedCount())
    }

    @Test
    fun clearingRemovesEverything() = runTest {
        val calendar = (repository.choose(own) as ChooseResult.Chosen).calendar
        pendingMeals(calendar.localId, 1)
        RoomMealStore(database).recordSuccess(1)

        repository.clearAll()

        assertNull(repository.calendar().first())
        assertEquals(0, repository.unsyncedCount())
        assertNull(database.mealSyncStatusDao().get())
    }
}
