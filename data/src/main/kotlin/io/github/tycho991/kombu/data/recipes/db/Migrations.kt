package io.github.tycho991.kombu.data.recipes.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
