package io.github.tycho991.kombu.data.tasks.db

import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.relations
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.storedProblem
import io.github.tycho991.kombu.data.recipes.db.toStored
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskKind
import io.github.tycho991.kombu.data.tasks.choreSchedule
import java.time.ZoneId

internal fun TaskListEntity.toModel(): LocalTaskList =
    LocalTaskList(localId, href, name, color, writable, ctag, state, purpose, owned, ownerName, sharedByMe)

internal fun LocalTaskList.toEntity(): TaskListEntity =
    TaskListEntity(localId, href, name, color, writable, ctag, state, purpose, owned, ownerName, sharedByMe)

internal fun TaskEntity.toModel(): LocalTask = LocalTask(
    localId = localId,
    listId = listId,
    href = href,
    base = baseIcs,
    baseEtag = baseEtag,
    local = localIcs,
    state = state,
    conflict = conflict,
    server = serverIcs,
    serverEtag = serverEtag,
    uploadError = uploadError,
    localChangeAt = localChangeAt,
    dueFromTick = dueFromTick,
)

/** The row for [this] task; the extracted columns come from the version the app shows. */
internal fun LocalTask.toEntity(): TaskEntity {
    val shown = shown?.let { VTodo.parse(it) }
    return TaskEntity(
        localId = localId,
        listId = listId,
        href = href,
        baseIcs = base,
        baseEtag = baseEtag,
        localIcs = local,
        state = state,
        conflict = conflict,
        serverIcs = server,
        serverEtag = serverEtag,
        uploadError = uploadError,
        localChangeAt = localChangeAt,
        uid = shown?.uid,
        summary = shown?.summary.orEmpty(),
        categories = shown?.categories.orEmpty().joinToString("\n"),
        completed = shown?.status == TaskStatus.COMPLETED,
        completedAt = shown?.completed?.toEpochMilli(),
        readable = shown != null,
        quantity = shown?.quantity,
        kind = shown?.kind(),
        dueDay = shown?.dueDate(ZoneId.systemDefault())?.toEpochDay(),
        choreInterval = shown?.interval,
        choreMonths = shown?.months,
        choreAnytime = shown?.isAnytime == true,
        effort = shown?.effort,
        relatedUid = shown?.relations?.let { all ->
            (all.firstOrNull { it.type == RelationType.SIBLING } ?: all.firstOrNull())?.uid
        },
        doneBy = shown?.donePerson?.login,
        doneByName = shown?.donePerson?.displayName,
        dueFromTick = dueFromTick,
    ).withStore(shown)
}

/** [this] row with the store columns of [shown] (design D2 of store-detection); none without a store. */
private fun TaskEntity.withStore(shown: VTodo?): TaskEntity {
    val storeId = shown?.storeId ?: return this
    return copy(
        storeId = storeId,
        storeRadius = shown.storeRadius,
        storeName = shown.location,
        storeLat = shown.geo?.latitude,
        storeLon = shown.geo?.longitude,
    )
}

/**
 * What [this] task is (design D4 of household-chores): a store link first (design D2 of store-detection), and a chore
 * whenever it has a schedule (design D5 of fixed-month-and-anytime-chores).
 */
internal fun VTodo.kind(): TaskKind = when {
    isStoreLink && storeId != null -> TaskKind.STORE
    isCompletionEntry -> TaskKind.DONE
    choreSchedule() != null -> TaskKind.CHORE
    else -> TaskKind.ONE_OFF
}

/** The row as the shopping list shows it, from the extracted columns (design D2 of shopping-list). */
internal fun TaskEntity.toItem(): ShoppingItem = ShoppingItem(
    localId = localId,
    listId = listId,
    summary = summary,
    categories = categories.split('\n').filter { it.isNotEmpty() },
    completed = completed,
    completedAt = completedAt,
    state = state,
    conflict = conflict,
    uploadError = uploadError,
    quantity = quantity,
)

internal fun TaskSyncStatusEntity.problemOrNull(): SyncProblem? = problem?.let { storedProblem(it, problemDetail) }

internal fun TaskSyncStatusEntity.withProblem(problem: SyncProblem): TaskSyncStatusEntity {
    val (kind, detail) = problem.toStored()
    return copy(problem = kind, problemDetail = detail)
}
