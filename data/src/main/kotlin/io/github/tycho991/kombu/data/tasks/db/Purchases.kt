package io.github.tycho991.kombu.data.tasks.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** How long the purchase and cooking histories keep an entry: one year, in milliseconds. */
internal const val HISTORY_KEEP_MILLIS = 365L * 24 * 60 * 60 * 1000

/**
 * Row of the `purchase` table: one tick-off of an item of a list, kept on the device only (design D4 of
 * thumb-reach-layout, spec "Purchase history"). The rows come from [PurchaseTriggers], never from Kotlin code. The
 * unique index counts a tick-off once: a local tick-off and its server echo carry the same `completedAt`.
 */
@Entity(
    tableName = "purchase",
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["localId"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["listId", "name", "boughtAt"], unique = true)],
)
internal data class PurchaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    /** The task's summary as stored at the tick-off. */
    val name: String,
    /** The task's `completedAt`, in epoch milliseconds. */
    val boughtAt: Long,
    /** The task's quantity as stored at the tick-off (design D3 of smarter-quantities), or `null` without one. */
    val quantity: String? = null,
)

/** Reads the `purchase` table; [PurchaseTriggers] writes it. */
@Dao
internal interface PurchaseDao {
    @Query("SELECT * FROM purchase WHERE listId = :listId ORDER BY boughtAt, id")
    fun observeForList(listId: Long): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchase ORDER BY boughtAt, id")
    suspend fun all(): List<PurchaseEntity>
}

/**
 * The SQLite triggers on `tasks` that fill `purchase` (design D4 of thumb-reach-layout). Room does not manage
 * triggers, so [create] runs in [io.github.tycho991.kombu.data.recipes.db.MIGRATION_5_6] and in [HistoryCallback] for
 * new installs. A migration that recreates `tasks` drops them and must call [create] again.
 *
 * A done task with a summary records its tick-off, with its quantity, when it is inserted, which covers a list's
 * first download, and when an update ticks it off or changes its `completedAt`, which covers local tick-offs and every
 * sync path.
 * Reopening adds nothing. The triggers delete nothing: [forgetOldHistory] forgets old entries when the database opens,
 * by the app's clock, so that a wrong date from another client cannot erase the history.
 *
 * The insert checks for an existing row itself instead of using `INSERT OR IGNORE`: the conflict clause of the outer
 * statement overrides the trigger's, and Room writes `UPDATE OR ABORT`.
 */
internal object PurchaseTriggers {
    private const val NOT_RECORDED =
        "WHERE NOT EXISTS (SELECT 1 FROM purchase " +
            "WHERE listId = NEW.listId AND name = NEW.summary AND boughtAt = NEW.completedAt); "

    private const val RECORD =
        "BEGIN " +
            "INSERT INTO purchase (listId, name, boughtAt, quantity) " +
            "SELECT NEW.listId, NEW.summary, NEW.completedAt, NEW.quantity " +
            NOT_RECORDED +
            "END"

    // The form before the purchase table had its quantity (version 11), for the migrations up to version 10.
    private const val RECORD_WITHOUT_QUANTITY =
        "BEGIN " +
            "INSERT INTO purchase (listId, name, boughtAt) SELECT NEW.listId, NEW.summary, NEW.completedAt " +
            NOT_RECORDED +
            "END"

    // Only shopping lists keep a purchase history; ticks in the chore list are no purchases (design D2 of
    // household-chores), and neither are store links (design D2 of store-detection).
    private const val DONE = "NEW.completed = 1 AND NEW.completedAt IS NOT NULL AND NEW.summary != '' " +
        "AND (NEW.kind IS NULL OR NEW.kind != 'STORE') " +
        "AND (SELECT purpose FROM task_lists WHERE localId = NEW.listId) = 'SHOPPING'"

    private fun statements(record: String) = listOf(
        "CREATE TRIGGER IF NOT EXISTS `purchase_on_insert` AFTER INSERT ON `tasks` WHEN $DONE $record",
        "CREATE TRIGGER IF NOT EXISTS `purchase_on_update` AFTER UPDATE OF `completed`, `completedAt` ON `tasks` " +
            "WHEN $DONE AND (OLD.completed = 0 OR OLD.completedAt IS NULL OR OLD.completedAt != NEW.completedAt) " +
            record,
    )

    /** Names of the triggers, for tests. */
    val names = listOf("purchase_on_insert", "purchase_on_update")

    /**
     * Creates the triggers if they do not exist. The migrations to versions before 11 pass [withQuantity] `false`:
     * their purchase table has no quantity yet, and a trigger that wrote one would fail on the next tick-off.
     */
    fun create(db: SupportSQLiteDatabase, withQuantity: Boolean = true) {
        statements(if (withQuantity) RECORD else RECORD_WITHOUT_QUANTITY).forEach(db::execSQL)
    }

    /** Drops the triggers, so that [create] can make them again in their current form. */
    fun drop(db: SupportSQLiteDatabase) {
        names.forEach { db.execSQL("DROP TRIGGER IF EXISTS `$it`") }
    }
}

/**
 * Forgets the purchases and cooking starts older than a year before [now], in epoch milliseconds (specs "Purchase
 * history" and "Cooking history").
 */
internal fun forgetOldHistory(db: SupportSQLiteDatabase, now: Long) {
    val before = arrayOf<Any>(now - HISTORY_KEEP_MILLIS)
    db.execSQL("DELETE FROM purchase WHERE boughtAt < ?", before)
    db.execSQL("DELETE FROM recipe_use WHERE usedAt < ?", before)
}

/** Creates the [PurchaseTriggers] in a new database, and runs [forgetOldHistory] by [clock] each time it opens. */
internal class HistoryCallback(private val clock: () -> Long) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        PurchaseTriggers.create(db)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        forgetOldHistory(db, clock())
    }
}
