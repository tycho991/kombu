package io.github.tycho991.kombu.data.tasks.db

import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.storedProblem
import io.github.tycho991.kombu.data.recipes.db.toStored
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem

internal fun TaskListEntity.toModel(): LocalTaskList = LocalTaskList(localId, href, name, color, writable, ctag, state)

internal fun LocalTaskList.toEntity(): TaskListEntity =
    TaskListEntity(localId, href, name, color, writable, ctag, state)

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
    )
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
