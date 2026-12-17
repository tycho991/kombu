package io.github.tycho991.kombu.data.meals.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Queries on the `plan_calendar` table, which holds at most one row. */
@Dao
internal interface PlanCalendarDao {
    @Insert
    suspend fun insert(calendar: PlanCalendarEntity): Long

    @Update
    suspend fun update(calendar: PlanCalendarEntity)

    @Query("DELETE FROM plan_calendar")
    suspend fun deleteAll()

    @Query("SELECT * FROM plan_calendar ORDER BY localId LIMIT 1")
    suspend fun get(): PlanCalendarEntity?

    @Query("SELECT * FROM plan_calendar ORDER BY localId LIMIT 1")
    fun observe(): Flow<PlanCalendarEntity?>

    @Query("SELECT * FROM plan_calendar WHERE localId = :localId")
    suspend fun byLocalId(localId: Long): PlanCalendarEntity?

    @Query("SELECT * FROM plan_calendar WHERE href = :href")
    suspend fun byHref(href: String): PlanCalendarEntity?

    /** Marks the own plan calendar at [href] as shared by the account (design D3 of list-sharing). */
    @Query("UPDATE plan_calendar SET sharedByMe = 1 WHERE href = :href AND owned = 1")
    suspend fun markSharedByMe(href: String)
}

/** Queries on the `meals` table. */
@Dao
internal interface MealDao {
    @Insert
    suspend fun insert(meal: MealEntity): Long

    @Update
    suspend fun update(meal: MealEntity)

    @Query("DELETE FROM meals WHERE localId = :localId")
    suspend fun delete(localId: Long)

    @Query("DELETE FROM meals")
    suspend fun deleteAll()

    @Query("SELECT * FROM meals WHERE localId = :localId")
    suspend fun byLocalId(localId: Long): MealEntity?

    @Query("SELECT * FROM meals WHERE localId = :localId")
    fun observe(localId: Long): Flow<MealEntity?>

    @Query("SELECT * FROM meals WHERE href = :href")
    suspend fun byHref(href: String): MealEntity?

    @Query("SELECT * FROM meals WHERE calendarId = :calendarId ORDER BY localId")
    suspend fun forCalendar(calendarId: Long): List<MealEntity>

    /** Changes waiting for upload, oldest first (design D6 of meal-plan). */
    @Query("SELECT * FROM meals WHERE state IN ('CREATED', 'CHANGED', 'DELETED') ORDER BY localChangeAt, localId")
    suspend fun pending(): List<MealEntity>
}

/** Read-only queries on the `meals` table for the app's screens and counts. */
@Dao
internal interface MealViewDao {
    /**
     * The readable meals not deleted here that may lie between [from] and [to] (epoch milliseconds), and every
     * recurring one; the repository places them exactly.
     */
    @Query(
        "SELECT * FROM meals WHERE state != 'DELETED' AND readable = 1 AND startAt IS NOT NULL " +
            "AND (recurring = 1 OR (startAt < :to AND endAt >= :from)) ORDER BY startAt, title COLLATE NOCASE, localId",
    )
    fun between(from: Long, to: Long): Flow<List<MealEntity>>

    /** The readable meals not deleted here, as [between] gives them, once. */
    @Query(
        "SELECT * FROM meals WHERE state != 'DELETED' AND readable = 1 AND startAt IS NOT NULL " +
            "AND (recurring = 1 OR (startAt < :to AND endAt >= :from)) ORDER BY startAt, title COLLATE NOCASE, localId",
    )
    suspend fun betweenOnce(from: Long, to: Long): List<MealEntity>

    @Query(
        "SELECT " +
            "COALESCE(SUM(CASE WHEN state IN ('CREATED', 'CHANGED', 'DELETED') THEN 1 ELSE 0 END), 0) AS pending, " +
            "COALESCE(SUM(CASE WHEN state = 'CONFLICT' THEN 1 ELSE 0 END), 0) AS conflicts, " +
            "COALESCE(SUM(CASE WHEN uploadError IS NOT NULL AND state != 'CONFLICT' THEN 1 ELSE 0 END), 0) " +
            "AS refused FROM meals",
    )
    fun counts(): Flow<MealCounts>

    @Query("SELECT COUNT(*) FROM meals WHERE state != 'SYNCED'")
    suspend fun countUnsynced(): Int

    /**
     * The start of each readable meal not deleted here, with the local recipe it points to: by Cookbook id, or by the
     * local recipe it waits for. A recurring meal counts once, with its first start.
     */
    @Query(
        "SELECT r.localId AS recipeLocalId, m.startAt AS at FROM meals m JOIN recipes r " +
            "ON r.remoteId = m.recipeId OR (m.recipeId IS NULL AND r.localId = m.pendingRecipeLocalId) " +
            "WHERE m.state != 'DELETED' AND m.readable = 1 AND m.startAt IS NOT NULL AND r.state != 'DELETED'",
    )
    fun recipeTimes(): Flow<List<RecipeTime>>

    /** The local id of the recipe with the Cookbook id [remoteId] when it is on the device and not deleted. */
    @Query("SELECT localId FROM recipes WHERE remoteId = :remoteId AND state != 'DELETED'")
    suspend fun recipeWithRemoteId(remoteId: String): Long?

    /** [localId] when that recipe is on the device and not deleted. */
    @Query("SELECT localId FROM recipes WHERE localId = :localId AND state != 'DELETED'")
    suspend fun recipeWithLocalId(localId: Long): Long?
}

/** Advances the meal change counter, creating the status row if needed; call it inside the change's transaction. */
internal suspend fun MealSyncStatusDao.bumpLocalChangeSeq() {
    if (incrementLocalChangeSeq() == 0) put(MealSyncStatusEntity(localChangeSeq = 1))
}

/** Queries on the single-row `meal_sync_status` table. */
@Dao
internal interface MealSyncStatusDao {
    @Query("SELECT * FROM meal_sync_status WHERE id = 0")
    suspend fun get(): MealSyncStatusEntity?

    @Query("SELECT * FROM meal_sync_status WHERE id = 0")
    fun observe(): Flow<MealSyncStatusEntity?>

    @Upsert
    suspend fun put(status: MealSyncStatusEntity)

    @Query("UPDATE meal_sync_status SET localChangeSeq = localChangeSeq + 1 WHERE id = 0")
    suspend fun incrementLocalChangeSeq(): Int

    @Query("DELETE FROM meal_sync_status")
    suspend fun deleteAll()
}

/** The start [at] of a meal, in epoch milliseconds, planned for the local recipe [recipeLocalId]. */
internal data class RecipeTime(val recipeLocalId: Long, val at: Long)
