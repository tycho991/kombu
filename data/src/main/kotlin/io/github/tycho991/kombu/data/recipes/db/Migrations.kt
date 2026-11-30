package io.github.tycho991.kombu.data.recipes.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.tycho991.kombu.caldavclient.VTodo

/**
 * Version 1 decided by a recipe's `image` field whether it has an image; Cookbook also serves an image file when
 * the field is empty. Every synced recipe stored without an image is therefore asked once more (design D4 of
 * recipe-image-files). Recipes created here have nothing to ask for, and ones deleted here are about to go. The
 * schema is unchanged.
 */
internal val MIGRATION_1_2: Migration =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "UPDATE recipes SET imageState = 'MISSING' " +
                    "WHERE imageState = 'NONE' AND remoteId IS NOT NULL AND state != 'DELETED'",
            )
        }
    }

/**
 * Adds the `quantity` column of design D3 of shopping-quantities and fills it from the version each task shows,
 * so that quantities another member's Kombu already wrote appear without waiting for the server to change.
 */
internal val MIGRATION_3_4: Migration =
    object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `quantity` TEXT")
            val quantities = db.query("SELECT localId, localIcs, baseIcs FROM tasks").use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        val shown = if (rows.isNull(1)) rows.getString(2) else rows.getString(1)
                        val quantity = shown?.let { VTodo.parse(it) }?.quantity
                        if (quantity != null) put(rows.getLong(0), quantity)
                    }
                }
            }
            quantities.forEach { (localId, quantity) ->
                db.execSQL("UPDATE tasks SET quantity = ? WHERE localId = ?", arrayOf<Any>(quantity, localId))
            }
        }
    }

/** Adds the task tables of design D2 of task-sync; recipe data stays as it is. Filled from the exported schema. */
internal val MIGRATION_2_3: Migration =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            TASK_TABLES.forEach(db::execSQL)
        }
    }

private val TASK_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `task_lists` (`localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `href` TEXT NOT NULL, `name` TEXT, `color` INTEGER, `writable` INTEGER NOT NULL," +
        " `ctag` TEXT, `state` TEXT NOT NULL)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_task_lists_href` ON `task_lists` (`href`)",
    "CREATE TABLE IF NOT EXISTS `tasks` (`localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `listId` INTEGER NOT NULL, `href` TEXT NOT NULL, `baseIcs` TEXT, `baseEtag` TEXT," +
        " `localIcs` TEXT, `state` TEXT NOT NULL, `conflict` TEXT, `serverIcs` TEXT," +
        " `serverEtag` TEXT, `uploadError` TEXT, `localChangeAt` INTEGER, `uid` TEXT," +
        " `summary` TEXT NOT NULL, `categories` TEXT NOT NULL, `completed` INTEGER NOT NULL," +
        " `completedAt` INTEGER, `readable` INTEGER NOT NULL," +
        " FOREIGN KEY(`listId`) REFERENCES `task_lists`(`localId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_tasks_href` ON `tasks` (`href`)",
    "CREATE INDEX IF NOT EXISTS `index_tasks_listId` ON `tasks` (`listId`)",
    "CREATE INDEX IF NOT EXISTS `index_tasks_state` ON `tasks` (`state`)",
    "CREATE TABLE IF NOT EXISTS `task_sync_status` (`id` INTEGER NOT NULL," +
        " `lastSuccessAt` INTEGER, `problem` TEXT, `problemDetail` TEXT," +
        " `localChangeSeq` INTEGER NOT NULL, PRIMARY KEY(`id`))",
)
