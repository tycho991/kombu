package io.github.tycho991.kombu.data.recipes.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.tycho991.kombu.data.meals.db.MealDao
import io.github.tycho991.kombu.data.meals.db.MealEntity
import io.github.tycho991.kombu.data.meals.db.MealSyncStatusDao
import io.github.tycho991.kombu.data.meals.db.MealSyncStatusEntity
import io.github.tycho991.kombu.data.meals.db.MealViewDao
import io.github.tycho991.kombu.data.meals.db.PlanCalendarDao
import io.github.tycho991.kombu.data.meals.db.PlanCalendarEntity
import io.github.tycho991.kombu.data.tasks.db.HistoryCallback
import io.github.tycho991.kombu.data.tasks.db.PurchaseDao
import io.github.tycho991.kombu.data.tasks.db.PurchaseEntity
import io.github.tycho991.kombu.data.tasks.db.PurchaseTriggers
import io.github.tycho991.kombu.data.tasks.db.StoreLinkDao
import io.github.tycho991.kombu.data.tasks.db.TaskDao
import io.github.tycho991.kombu.data.tasks.db.TaskEntity
import io.github.tycho991.kombu.data.tasks.db.TaskListDao
import io.github.tycho991.kombu.data.tasks.db.TaskListEntity
import io.github.tycho991.kombu.data.tasks.db.TaskSyncStatusDao
import io.github.tycho991.kombu.data.tasks.db.TaskSyncStatusEntity
import io.github.tycho991.kombu.data.tasks.db.TaskViewDao

/** File name of the recipe database; the app's backup rules exclude it (spec "Local recipe data stays here"). */
const val RECIPE_DATABASE_NAME = "recipes.db"

/**
 * The local recipe copy (design D4 of recipe-sync), the chosen task lists (design D2 of task-sync) and the plan
 * calendar (design D4 of meal-plan), with the purchase and cooking histories (designs D4 and D5 of thumb-reach-layout).
 * Version 11; the schemas are exported to `data/schemas`. [MIGRATION_1_2] asks once more for the images of recipes
 * stored without one, [MIGRATION_2_3] adds the task tables, [MIGRATION_3_4] the task quantity, [MIGRATION_4_5] the
 * meal tables, [MIGRATION_5_6] the histories, [MIGRATION_6_7] the purpose of a list and the chore columns, and
 * [MIGRATION_7_8] the columns of chores on fixed months and anytime chores, and [MIGRATION_8_9] the owner and sharing
 * of lists and the plan calendar, [MIGRATION_9_10] the store columns of tasks, and [MIGRATION_10_11] the quantity of
 * a purchase. There is no destructive migration
 * fallback, because the database holds changes that are not on the server yet. Open it with [open] or [inMemory],
 * which also create the [PurchaseTriggers] of a new database and forget old history
 * entries on each open ([HistoryCallback]).
 */
@Database(
    entities = [
        RecipeEntity::class,
        SyncStatusEntity::class,
        TaskListEntity::class,
        TaskEntity::class,
        TaskSyncStatusEntity::class,
        PlanCalendarEntity::class,
        MealEntity::class,
        MealSyncStatusEntity::class,
        PurchaseEntity::class,
        RecipeUseEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
// Room needs one abstract function per DAO; they belong to this class and cannot move elsewhere.
@Suppress("TooManyFunctions")
abstract class KombuDatabase : RoomDatabase() {
    internal abstract fun recipeDao(): RecipeDao

    internal abstract fun syncStatusDao(): SyncStatusDao

    internal abstract fun taskListDao(): TaskListDao

    internal abstract fun taskDao(): TaskDao

    internal abstract fun taskViewDao(): TaskViewDao

    internal abstract fun storeLinkDao(): StoreLinkDao

    internal abstract fun taskSyncStatusDao(): TaskSyncStatusDao

    internal abstract fun planCalendarDao(): PlanCalendarDao

    internal abstract fun mealDao(): MealDao

    internal abstract fun mealViewDao(): MealViewDao

    internal abstract fun mealSyncStatusDao(): MealSyncStatusDao

    internal abstract fun purchaseDao(): PurchaseDao

    internal abstract fun recipeUseDao(): RecipeUseDao

    /** Opens the database file of the app. */
    companion object {
        /**
         * Opens the recipe database in the app's database directory; [clock], the current time in epoch milliseconds,
         * decides which history entries are old enough to forget.
         */
        fun open(context: Context, clock: () -> Long = System::currentTimeMillis): KombuDatabase = Room
            .databaseBuilder(context.applicationContext, KombuDatabase::class.java, RECIPE_DATABASE_NAME)
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
            )
            .addCallback(HistoryCallback(clock))
            .build()

        /** Opens an empty database in memory, for tests. */
        fun inMemory(context: Context): KombuDatabase = Room
            .inMemoryDatabaseBuilder(context.applicationContext, KombuDatabase::class.java)
            .addCallback(HistoryCallback(System::currentTimeMillis))
            .build()
    }
}
