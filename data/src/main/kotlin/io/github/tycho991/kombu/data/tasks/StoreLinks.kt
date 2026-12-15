package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskEntity
import io.github.tycho991.kombu.data.tasks.db.bumpLocalChangeSeq
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.UUID

/**
 * A store as Kombu records it on a task (design D3 of store-detection): its OpenStreetMap [id], such as `way/456`,
 * its [name] and [address], and its center.
 */
data class StoreMark(
    val id: String,
    val name: String,
    val address: String?,
    val latitude: Double,
    val longitude: Double,
) {
    /** The text of `LOCATION`: the name, with the address after a comma when it is known. */
    val location: String get() = address?.let { "$name, $it" } ?: name
}

/** A store linked to the shopping list [listId] (spec "Linking a store to a list"). */
data class LinkedStore(
    val listId: Long,
    val id: String,
    val name: String,
    val address: String?,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    /** When the link was made, in epoch milliseconds, or `null` when unknown. */
    val linkedAt: Long?,
)

/** The radius of a link that names none, in meters, the radius of a single point (design D1 of store-detection). */
const val DEFAULT_STORE_RADIUS_METERS = 40

/**
 * The links of stores to shopping lists: completed helper tasks in the shared list (design D2 of store-detection),
 * written and deleted as pending changes like any task, so that they sync and their conflicts are detected.
 */
class StoreLinkRepository(
    private val database: KombuDatabase,
    private val tasks: TaskRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    private val lists = database.taskListDao()
    private val rows = database.taskDao()
    private val views = database.storeLinkDao()
    private val status = database.taskSyncStatusDao()

    /** The stores linked to every shopping list, newest link first, each store once per list. */
    fun linkedStores(): Flow<List<LinkedStore>> = views.storeLinks().map { links ->
        links.mapNotNull { it.toLinkedStore() }.distinctBy { it.listId to it.id }
    }

    /**
     * Links [store] with [radiusMeters] to the list [listId]: a completed task named like the store, to be uploaded
     * on the next sync. A list that is gone or read-only is refused, and nothing changes.
     */
    suspend fun link(listId: Long, store: StoreMark, radiusMeters: Int): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val uid = newUid()
        val todo = VTodo.new(uid, store.name, clock).apply {
            recordStore(store.id, store.location, GeoPosition(store.latitude, store.longitude))
            isStoreLink = true
            storeRadius = radiusMeters.coerceAtLeast(1)
            complete(clock.instant())
        }
        val task = LocalTask(
            listId = listId,
            href = list.taskHref(uid),
            local = todo.toIcs(),
            state = TaskState.CREATED,
            localChangeAt = clock.millis(),
        )
        val localId = rows.insert(task.toEntity())
        status.bumpLocalChangeSeq()
        EditResult.Done(localId)
    }

    /**
     * Removes every link of the store [storeId] from the list [listId]. A list that is gone or read-only is refused;
     * a link in conflict stays and comes up as a conflict. Returns the first refusal, else [EditResult.Done] with
     * the list's id.
     */
    suspend fun unlink(listId: Long, storeId: String): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        views.storeLinksOf(listId, storeId).forEach { tasks.delete(it.localId) }
        EditResult.Done(listId)
    }
}

private fun TaskEntity.toLinkedStore(): LinkedStore? {
    val id = storeId
    val latitude = storeLat
    val longitude = storeLon
    if (id == null || latitude == null || longitude == null) return null
    val prefix = "$summary, "
    return LinkedStore(
        listId = listId,
        id = id,
        name = summary,
        address = storeName?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() },
        latitude = latitude,
        longitude = longitude,
        radiusMeters = storeRadius ?: DEFAULT_STORE_RADIUS_METERS,
        linkedAt = completedAt,
    )
}
