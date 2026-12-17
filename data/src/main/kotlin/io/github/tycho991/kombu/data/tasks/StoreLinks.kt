package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.StoreAisle
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeAisles
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskEntity
import io.github.tycho991.kombu.data.tasks.db.bumpLocalChangeSeq
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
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

/**
 * The learned order of a store in a list (design D3 of store-order): the average place of each category, with the
 * spelling of the newest link that has it.
 */
data class StoreOrder(val places: Map<String, Double>)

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
     * The learned order of the store [storeId] in the list [listId], from all its links there, categories compared
     * ignoring case; `null` when the store is not linked to the list or nothing is learned yet.
     */
    fun order(listId: Long, storeId: String): Flow<StoreOrder?> = views.storeLinks()
        .map { rows -> orderOf(rows.filter { it.listId == listId && it.storeId == storeId }) }
        .distinctUntilChanged()

    /**
     * Notes that [category] came at [place] in a visit of the store [storeId], on its most recently linked link in
     * the list [listId], as a pending change. A gone or read-only list is refused. Links in conflict, unreadable or
     * without a position are skipped; a store with no other link in the list gives [EditResult.NotFound].
     */
    suspend fun learn(listId: Long, storeId: String, category: String, place: Int): EditResult =
        database.withTransaction {
            val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
            refusal(list)?.let { return@withTransaction it }
            // Only a readable link with a position, as storeLinks() reads, that is not in conflict and can change.
            val newest = views.storeLinksOf(listId, storeId)
                .filter { it.readable && it.storeLat != null && it.storeLon != null && it.conflict == null }
                .maxWithOrNull(compareBy<TaskEntity> { it.completedAt ?: Long.MIN_VALUE }.thenBy { it.localId })
                ?: return@withTransaction EditResult.NotFound
            tasks.change(newest.localId, TaskEdit.AddToAisle(category, place))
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
     * Removes every link of the store [storeId] from the list [listId]. A list that is gone or read-only is refused.
     * A link in conflict is removed as well, since no screen shows it and removing a link wins, unless another app
     * made its server version something other than a link of this store: that version is kept (design D2 of
     * store-order). Returns the first refusal, else [EditResult.Done] with the list's id.
     */
    suspend fun unlink(listId: Long, storeId: String): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val results = views.storeLinksOf(listId, storeId).map { row ->
            if (row.conflict == null) tasks.delete(row.localId) else settle(row.toModel(), storeId)
        }
        results.firstOrNull { it !is EditResult.Done } ?: EditResult.Done(listId)
    }

    /**
     * Removes a link of the store [storeId] in conflict, aimed at the server's version as keeping one's own side of a
     * conflict does. A server version that another app made something other than a link of that store is kept as
     * that instead (design D2 of store-order).
     */
    private suspend fun settle(link: LocalTask, storeId: String): EditResult {
        val server = link.server
        val keep = server != null && VTodo.parse(server)?.takeIf { it.isStoreLink }?.storeId != storeId
        val settled = link.copy(
            base = server ?: link.base,
            baseEtag = link.serverEtag ?: link.baseEtag,
            local = null,
            state = if (keep) TaskState.SYNCED else TaskState.DELETED,
            conflict = null,
            server = null,
            serverEtag = null,
            uploadError = null,
            dueFromTick = false,
            localChangeAt = if (keep) null else clock.millis(),
        )
        rows.update(settled.toEntity())
        if (!keep) status.bumpLocalChangeSeq()
        return EditResult.Done(link.localId)
    }
}

/** The order learned on [links], newest first: visits and sums added per category key. */
private fun orderOf(links: List<TaskEntity>): StoreOrder? {
    val totals = LinkedHashMap<String, StoreAisle>()
    links.mapNotNull { row -> row.toModel().shown?.let { VTodo.parse(it) } }
        .flatMap { it.storeAisles }
        .forEach { aisle ->
            val total = totals[aisle.key]
            totals[aisle.key] = total?.copy(visits = total.visits + aisle.visits, sum = total.sum + aisle.sum) ?: aisle
        }
    val places = totals.values.associate { aisle -> aisle.category to checkNotNull(aisle.averagePlace) }
    return places.takeIf { it.isNotEmpty() }?.let(::StoreOrder)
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
