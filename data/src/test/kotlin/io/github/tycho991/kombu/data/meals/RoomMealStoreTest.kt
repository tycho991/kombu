package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.data.meals.db.MealSyncStatusEntity
import io.github.tycho991.kombu.data.meals.db.problemOrNull
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 2.3 of meal-plan: the engine's store writes only over what it read. */
@RunWith(RobolectricTestRunner::class)
class RoomMealStoreTest {
    private val database = inMemoryDatabase()
    private val store = RoomMealStore(database) { berlin }

    @After
    fun close() {
        database.close()
    }

    private suspend fun calendar(): PlanCalendar {
        database.planCalendarDao().insert(planCalendar().toEntity())
        return checkNotNull(store.calendar())
    }

    @Test
    fun insertsMealsOnlyIntoTheCalendarAndFreeAddresses() = runTest {
        val calendar = calendar()
        val meal = syncedMeal(calendar.localId, "a", "Linsensuppe", "2026-12-04T18:30")

        val inserted = checkNotNull(store.insert(meal))

        assertNull(store.insert(meal))
        assertNull(store.insert(meal.copy(calendarId = calendar.localId + 1, href = "${PLAN_HREF}b.ics")))
        assertEquals(listOf(inserted), store.meals(calendar.localId))
    }

    @Test
    fun replacesAndRemovesOnlyWhatWasRead() = runTest {
        val calendar = calendar()
        val read = checkNotNull(store.insert(syncedMeal(calendar.localId, "a", "Linsensuppe", "2026-12-04T18:30")))
        val edited = read.copy(local = mealIcs("a", "Dal", "2026-12-04T18:30"), state = TaskState.CHANGED)

        assertTrue(store.replace(read, edited))
        assertFalse(store.replace(read, read.copy(baseEtag = "\"x\"")))
        assertEquals(listOf(edited), store.pending())
        assertFalse(store.remove(read))
        assertTrue(store.remove(edited))
        assertTrue(store.meals(calendar.localId).isEmpty())
    }

    @Test
    fun replacesTheCalendarOnlyOverWhatWasRead() = runTest {
        val read = calendar()
        val updated = read.copy(ctag = "c2", writable = false)

        assertTrue(store.replaceCalendar(read, updated))
        assertFalse(store.replaceCalendar(read, read.copy(name = "x")))
        assertEquals(updated, store.calendar())
    }

    @Test
    fun recordsSuccessAndProblems() = runTest {
        assertEquals(0, store.localChangeSeq())

        store.recordProblem(SyncProblem.Offline)
        assertEquals(SyncProblem.Offline, database.mealSyncStatusDao().get()?.problemOrNull())
        store.recordSuccess(42)

        assertEquals(MealSyncStatusEntity(lastSuccessAt = 42), database.mealSyncStatusDao().get())
    }
}
