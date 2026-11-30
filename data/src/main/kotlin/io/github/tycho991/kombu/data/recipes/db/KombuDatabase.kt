package io.github.tycho991.kombu.data.recipes.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
 * The local recipe copy (design D4 of recipe-sync) and the chosen task lists (design D2 of task-sync). Version 4;
 * the schemas are exported to `data/schemas`. [MIGRATION_1_2] asks once more for the images of recipes stored
 * without one, [MIGRATION_2_3] adds the task tables, and [MIGRATION_3_4] the task quantity. There is no destructive
 * migration fallback, because the database holds changes that are not on the server yet.
 */
@Database(
    entities = [
        RecipeEntity::class,
        SyncStatusEntity::class,
        TaskListEntity::class,
        TaskEntity::class,
        TaskSyncStatusEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class KombuDatabase : RoomDatabase() {
    internal abstract fun recipeDao(): RecipeDao

    internal abstract fun syncStatusDao(): SyncStatusDao

    internal abstract fun taskListDao(): TaskListDao

    internal abstract fun taskDao(): TaskDao

    internal abstract fun taskViewDao(): TaskViewDao

    internal abstract fun taskSyncStatusDao(): TaskSyncStatusDao

    /** Opens the database file of the app. */
    companion object {
        /** Opens the recipe database in the app's database directory. */
        fun open(context: Context): KombuDatabase = Room
            .databaseBuilder(context.applicationContext, KombuDatabase::class.java, RECIPE_DATABASE_NAME)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }
}
