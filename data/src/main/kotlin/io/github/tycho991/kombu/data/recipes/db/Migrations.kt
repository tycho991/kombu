package io.github.tycho991.kombu.data.recipes.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.tasks.db.PurchaseTriggers
import io.github.tycho991.kombu.data.tasks.db.kind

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

/** Adds the meal tables of design D4 of meal-plan; recipes and tasks stay. Filled from the exported schema. */
internal val MIGRATION_4_5: Migration =
    object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MEAL_TABLES.forEach(db::execSQL)
        }
    }

private val MEAL_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `plan_calendar` (`localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `href` TEXT NOT NULL, `name` TEXT, `color` INTEGER, `description` TEXT," +
        " `writable` INTEGER NOT NULL, `owned` INTEGER NOT NULL, `ctag` TEXT, `state` TEXT NOT NULL," +
        " `syncedFrom` INTEGER, `breakfast` INTEGER NOT NULL, `lunch` INTEGER NOT NULL," +
        " `dinner` INTEGER NOT NULL)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_plan_calendar_href` ON `plan_calendar` (`href`)",
    "CREATE TABLE IF NOT EXISTS `meals` (`localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `calendarId` INTEGER NOT NULL, `href` TEXT NOT NULL, `baseIcs` TEXT, `baseEtag` TEXT," +
        " `localIcs` TEXT, `state` TEXT NOT NULL, `conflict` TEXT, `serverIcs` TEXT, `serverEtag` TEXT," +
        " `uploadError` TEXT, `localChangeAt` INTEGER, `pendingRecipeLocalId` INTEGER, `uid` TEXT," +
        " `title` TEXT NOT NULL, `startAt` INTEGER, `endAt` INTEGER, `allDay` INTEGER NOT NULL," +
        " `recurring` INTEGER NOT NULL, `recipeId` TEXT, `url` TEXT, `servings` INTEGER," +
        " `readable` INTEGER NOT NULL," +
        " FOREIGN KEY(`calendarId`) REFERENCES `plan_calendar`(`localId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_meals_href` ON `meals` (`href`)",
    "CREATE INDEX IF NOT EXISTS `index_meals_calendarId` ON `meals` (`calendarId`)",
    "CREATE INDEX IF NOT EXISTS `index_meals_state` ON `meals` (`state`)",
    "CREATE INDEX IF NOT EXISTS `index_meals_startAt` ON `meals` (`startAt`)",
    "CREATE TABLE IF NOT EXISTS `meal_sync_status` (`id` INTEGER NOT NULL, `lastSuccessAt` INTEGER," +
        " `problem` TEXT, `problemDetail` TEXT, `localChangeSeq` INTEGER NOT NULL, PRIMARY KEY(`id`))",
)

/**
 * Adds the purchase and cooking histories of designs D4 and D5 of thumb-reach-layout, with the [PurchaseTriggers]
 * that fill the purchases. Every done task counts once, with its last tick-off (spec "Purchase history"). Filled from
 * the exported schema.
 */
internal val MIGRATION_5_6: Migration =
    object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            HISTORY_TABLES.forEach(db::execSQL)
            PurchaseTriggers.create(db, withQuantity = false)
            db.execSQL(
                "INSERT OR IGNORE INTO purchase (listId, name, boughtAt) SELECT listId, summary, completedAt " +
                    "FROM tasks WHERE completed = 1 AND completedAt IS NOT NULL AND summary != ''",
            )
        }
    }

/**
 * Version 7 (design D1, D2 and D10 of household-chores): every chosen list gets a purpose, shopping for the lists
 * chosen so far; the task rows get the extracted chore columns, empty for existing rows; the purchase triggers
 * record ticks of shopping lists only.
 */
internal val MIGRATION_6_7: Migration =
    object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `task_lists` ADD COLUMN `purpose` TEXT NOT NULL DEFAULT 'SHOPPING'")
            listOf("kind", "choreInterval", "effort", "relatedUid", "doneBy", "doneByName").forEach {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `$it` TEXT")
            }
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `dueDay` INTEGER")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `dueFromTick` INTEGER NOT NULL DEFAULT 0")
            PurchaseTriggers.drop(db)
            PurchaseTriggers.create(db, withQuantity = false)
        }
    }

/**
 * Version 8 (design D5 of fixed-month-and-anytime-chores): the task rows get the extracted columns of the chosen
 * months and the anytime marker. Rows that an older version already pulled with these properties are found with
 * `LIKE` and get their kind and the new columns extracted once more from their shown version. Only extracted columns
 * are written, so no change becomes pending.
 */
internal val MIGRATION_7_8: Migration =
    object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `choreMonths` TEXT")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `choreAnytime` INTEGER NOT NULL DEFAULT 0")
            extractScheduleAgain(db)
        }
    }

/**
 * Adds who owns a chosen list or the plan calendar and whether it is shared (design D4 of shared-list-names). Rows
 * start as owned and not shared, and the next sync fills them; a list whose address Nextcloud gave a sharee
 * (`_shared_by_`) starts as not owned, so that it keeps its mark until then.
 */
internal val MIGRATION_8_9: Migration =
    object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `task_lists` ADD COLUMN `owned` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `task_lists` ADD COLUMN `ownerName` TEXT")
            db.execSQL("ALTER TABLE `task_lists` ADD COLUMN `sharedByMe` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE `task_lists` SET `owned` = 0 WHERE `href` LIKE '%\\_shared\\_by\\_%' ESCAPE '\\'")
            db.execSQL("ALTER TABLE `plan_calendar` ADD COLUMN `ownerName` TEXT")
            db.execSQL("ALTER TABLE `plan_calendar` ADD COLUMN `sharedByMe` INTEGER NOT NULL DEFAULT 0")
        }
    }

/**
 * Adds the store columns of tasks (design D2 of store-detection), extracts them and the kind again from tasks that
 * name a store, forgets purchases that store links made before Kombu knew them, and re-creates the purchase triggers
 * so that store links make none.
 */
internal val MIGRATION_9_10: Migration =
    object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `storeId` TEXT")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `storeRadius` INTEGER")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `storeName` TEXT")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `storeLat` REAL")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `storeLon` REAL")
            extractStoresAgain(db)
            db.execSQL(
                "DELETE FROM purchase WHERE EXISTS (SELECT 1 FROM tasks t WHERE t.kind = 'STORE' " +
                    "AND t.listId = purchase.listId AND t.summary = purchase.name " +
                    "AND t.completedAt = purchase.boughtAt)",
            )
            PurchaseTriggers.drop(db)
            PurchaseTriggers.create(db, withQuantity = false)
        }
    }

/**
 * Adds the quantity of a purchase (design D3 of smarter-quantities): each tick-off whose done task is still in its
 * list takes that task's quantity, the others stay without one, and the purchase triggers are re-created so that
 * they record the quantity from now on.
 */
internal val MIGRATION_10_11: Migration =
    object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `purchase` ADD COLUMN `quantity` TEXT")
            db.execSQL(
                "UPDATE purchase SET quantity = (SELECT t.quantity FROM tasks t WHERE t.listId = purchase.listId " +
                    "AND t.summary = purchase.name AND t.completed = 1 AND t.completedAt = purchase.boughtAt " +
                    "AND t.quantity IS NOT NULL LIMIT 1)",
            )
            PurchaseTriggers.drop(db)
            PurchaseTriggers.create(db)
        }
    }

private fun extractStoresAgain(db: SupportSQLiteDatabase) {
    val shown = "COALESCE(localIcs, baseIcs)"
    val rows = db.query("SELECT localId, $shown FROM tasks WHERE $shown LIKE '%X-KOMBU-STORE%'").use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
    }
    rows.forEach { (localId, ics) ->
        val todo = VTodo.parse(ics) ?: return@forEach
        val storeId = todo.storeId
        db.execSQL(
            "UPDATE tasks SET kind = ?, storeId = ?, storeRadius = ?, storeName = ?, storeLat = ?, storeLon = ? " +
                "WHERE localId = ?",
            arrayOf<Any?>(
                todo.kind().name,
                storeId,
                storeId?.let { todo.storeRadius },
                storeId?.let { todo.location },
                storeId?.let { todo.geo?.latitude },
                storeId?.let { todo.geo?.longitude },
                localId,
            ),
        )
    }
}

private fun extractScheduleAgain(db: SupportSQLiteDatabase) {
    val shown = "COALESCE(localIcs, baseIcs)"
    val rows = db.query(
        "SELECT localId, $shown FROM tasks " +
            "WHERE $shown LIKE '%X-KOMBU-MONTHS%' OR $shown LIKE '%X-KOMBU-ANYTIME%'",
    ).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
    }
    rows.forEach { (localId, ics) ->
        val todo = VTodo.parse(ics) ?: return@forEach
        db.execSQL(
            "UPDATE tasks SET kind = ?, choreMonths = ?, choreAnytime = ? WHERE localId = ?",
            arrayOf<Any?>(todo.kind().name, todo.months, if (todo.isAnytime) 1 else 0, localId),
        )
    }
}

private val HISTORY_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `purchase` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `listId` INTEGER NOT NULL, `name` TEXT NOT NULL, `boughtAt` INTEGER NOT NULL," +
        " FOREIGN KEY(`listId`) REFERENCES `task_lists`(`localId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_listId_name_boughtAt`" +
        " ON `purchase` (`listId`, `name`, `boughtAt`)",
    "CREATE TABLE IF NOT EXISTS `recipe_use` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
        " `recipeId` INTEGER NOT NULL, `usedAt` INTEGER NOT NULL," +
        " FOREIGN KEY(`recipeId`) REFERENCES `recipes`(`localId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_recipe_use_recipeId` ON `recipe_use` (`recipeId`)",
)
