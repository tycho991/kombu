package io.github.tycho991.kombu.data.meals

import androidx.room.withTransaction
import io.github.tycho991.kombu.data.meals.db.MealSyncStatusEntity
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.meals.db.toModel
import io.github.tycho991.kombu.data.meals.db.withProblem
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import java.time.ZoneId

/** [LocalMealStore] on top of the Room database; floating times are read in the [zone] of the device. */
class RoomMealStore(private val database: KombuDatabase, private val zone: () -> ZoneId = ZoneId::systemDefault) :
    LocalMealStore {
    private val calendars = database.planCalendarDao()
    private val meals = database.mealDao()
    private val status = database.mealSyncStatusDao()

    override suspend fun calendar(): PlanCalendar? = calendars.get()?.toModel()

    override suspend fun replaceCalendar(expected: PlanCalendar, updated: PlanCalendar): Boolean =
        database.withTransaction {
            val matches = calendars.byLocalId(expected.localId)?.toModel() == expected
            if (matches) calendars.update(updated.copy(localId = expected.localId).toEntity())
            matches
        }

    override suspend fun meals(calendarId: Long): List<LocalMeal> = meals.forCalendar(calendarId).map { it.toModel() }

    override suspend fun pending(): List<LocalMeal> = meals.pending().map { it.toModel() }

    override suspend fun insert(meal: LocalMeal): LocalMeal? = database.withTransaction {
        if (calendars.byLocalId(meal.calendarId) == null || meals.byHref(meal.href) != null) {
            null
        } else {
            meal.copy(localId = meals.insert(meal.copy(localId = 0).toEntity(zone())))
        }
    }

    override suspend fun replace(expected: LocalMeal, updated: LocalMeal): Boolean = database.withTransaction {
        val matches = meals.byLocalId(expected.localId)?.toModel() == expected
        if (matches) meals.update(updated.copy(localId = expected.localId).toEntity(zone()))
        matches
    }

    override suspend fun remove(expected: LocalMeal): Boolean = database.withTransaction {
        val matches = meals.byLocalId(expected.localId)?.toModel() == expected
        if (matches) meals.delete(expected.localId)
        matches
    }

    override suspend fun localChangeSeq(): Long = status.get()?.localChangeSeq ?: 0

    override suspend fun recordSuccess(at: Long) {
        updateStatus { it.copy(lastSuccessAt = at, problem = null, problemDetail = null) }
    }

    override suspend fun recordProblem(problem: SyncProblem) {
        updateStatus { it.withProblem(problem) }
    }

    private suspend fun updateStatus(change: (MealSyncStatusEntity) -> MealSyncStatusEntity) {
        database.withTransaction { status.put(change(status.get() ?: MealSyncStatusEntity())) }
    }
}
