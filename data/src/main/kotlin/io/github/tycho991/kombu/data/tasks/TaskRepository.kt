package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addToAisle
import io.github.tycho991.kombu.caldavclient.clearStore
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.renameAisle
import io.github.tycho991.kombu.caldavclient.storeRecordable
import io.github.tycho991.kombu.caldavclient.taskHref
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.bumpLocalChangeSeq
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toItem
import io.github.tycho991.kombu.data.tasks.db.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock
import java.util.Locale
import java.util.UUID

/** A change to one task the user makes in Kombu (design D4 of task-sync). */
sealed interface TaskEdit {
    /** A new summary. */
    data class Rename(val summary: String) : TaskEdit

    /** New categories, replacing the old ones. */
    data class SetCategories(val categories: List<String>) : TaskEdit

    /** A new quantity in its stored form, such as `500 g`, or `null` to clear it (design D3 of shopping-quantities). */
    data class SetQuantity(val quantity: String?) : TaskEdit

    /** Ticks the task off now. */
    data object Complete : TaskEdit

    /** Ticks the task off now in [store], which it records (design D3 of store-detection). */
    data class CompleteIn(val store: StoreMark) : TaskEdit

    /** Opens a completed task again, without the store it was bought in. */
    data object Reopen : TaskEdit

    /**
     * Opens a done task again because the user adds its name once more (design D5 of shopping-suggestions): with the
     * typed [quantity], or none, and with [category] where the task has no category yet.
     */
    data class Reuse(val quantity: String?, val category: String?) : TaskEdit

    /** One more visit in which [category] came at [place], on a store link (design D3 of store-order). */
    data class AddToAisle(val category: String, val place: Int) : TaskEdit
}

/** The outcome of an edit. */
sealed interface EditResult {
    /** The edit is stored as a pending change of the task [localId]. */
    data class Done(val localId: Long) : EditResult

    /** The account may only read the list; nothing changed. */
    data object ReadOnly : EditResult

    /** The list is gone from the account; nothing changed. */
    data object ListGone : EditResult

    /** The task is in conflict and waits for the user's decision; nothing changed. */
    data object InConflict : EditResult

    /** There is no such task, or it is deleted or unreadable; nothing changed. */
    data object NotFound : EditResult
}

/** The outcome of renaming or removing a category in a whole list (design D6 of item-details-redesign). */
sealed interface CategoryEditResult {
    /** [changed] tasks are stored as pending changes; [leftOut] tasks in conflict kept the category. */
    data class Done(val changed: Int, val leftOut: Int) : CategoryEditResult

    /** The edit was refused for the whole list ([EditResult.ReadOnly] or [EditResult.ListGone]); nothing changed. */
    data class Refused(val reason: EditResult) : CategoryEditResult
}

/**
 * Whether [a] and [b] name the same category: equal ignoring case and surrounding spaces, which another client may
 * have written, the same on every device.
 */
fun sameCategory(a: String, b: String): Boolean = a.trim().lowercase(Locale.ROOT) == b.trim().lowercase(Locale.ROOT)

/**
 * [categories] with every category that is [sameCategory] as [from] replaced by [to], or dropped when [to] is `null`;
 * a category that appears twice afterwards, as after a merge, is kept once, at its first place.
 */
fun replacedCategory(categories: List<String>, from: String, to: String?): List<String> =
    categories.mapNotNull { if (sameCategory(it, from)) to else it }.distinctBy { it.trim().lowercase(Locale.ROOT) }

/**
 * The tasks of the chosen lists on the device: offline edits with at most one pending change per task, and
 * conflict resolution (design D4 and D8 of task-sync). Every edit is one transaction and raises the change
 * counter, so a running sync uploads it in the same run.
 */
// The repository is the one entry point to the local tasks; each function is one use case of the screens or the
// sync, and splitting it would scatter the transactions that keep the tasks consistent.
@Suppress("TooManyFunctions")
class TaskRepository(
    private val database: KombuDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()
    private val views = database.taskViewDao()
    private val status = database.taskSyncStatusDao()
    private val purchases = database.purchaseDao()

    /** The tasks the app shows for the list [listId]: open ones first, deleted and unreadable ones left out. */
    fun tasks(listId: Long): Flow<List<LocalTask>> = views.visible(listId).map { rows -> rows.map { it.toModel() } }

    /**
     * The items of the list [listId] as the shopping list shows them, without parsing (design D2 of shopping-list);
     * with `null`, the items of every chosen list, the source of the categories the household gave its items (design
     * D6 of shopping-suggestions).
     */
    fun items(listId: Long?): Flow<List<ShoppingItem>> =
        (listId?.let(views::visible) ?: views.visibleInAll()).map { rows -> rows.map { it.toItem() } }

    /**
     * The purchase history of the list [listId], oldest first (spec "Purchase history"). Triggers on the task table
     * keep it; stopping to use the list and logout delete it with the list.
     */
    fun purchases(listId: Long): Flow<List<Purchase>> =
        purchases.observeForList(listId).map { rows -> rows.map { Purchase(it.name, it.boughtAt, it.quantity) } }

    /** The task [localId] as stored, for a conflict view; `null` when there is none. */
    suspend fun task(localId: Long): LocalTask? = tasks.byLocalId(localId)?.toModel()

    /**
     * Creates a task with [summary], [categories] and the stored [quantity] in the list [listId], to be uploaded on
     * the next sync.
     */
    suspend fun create(
        listId: Long,
        summary: String,
        categories: List<String> = emptyList(),
        quantity: String? = null,
    ): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val uid = newUid()
        val todo = VTodo.new(
            uid,
            summary,
            clock,
        ).apply {
            if (categories.isNotEmpty()) this.categories = categories
            if (quantity != null) this.quantity = quantity
        }
        val task = LocalTask(
            listId = listId,
            href = list.taskHref(uid),
            local = todo.toIcs(),
            state = TaskState.CREATED,
            localChangeAt = clock.millis(),
        )
        val localId = tasks.insert(task.toEntity())
        status.bumpLocalChangeSeq()
        EditResult.Done(localId)
    }

    /**
     * Applies [edits] in order to the task [localId] and stores them as one pending change, in one transaction with
     * one rise of the change counter, so a sync uploads all of them or none (design D1 of atomic-item-edits). The
     * checks for conflict, read-only and gone run once, before any edit; a refusal stores nothing. A call without
     * edits writes nothing and returns [EditResult.Done].
     */
    suspend fun change(localId: Long, vararg edits: TaskEdit): EditResult = if (edits.isEmpty()) {
        EditResult.Done(localId)
    } else {
        database.withTransaction {
            val task = tasks.byLocalId(localId)?.toModel()
            check(task)?.let { return@withTransaction it }
            val todo = task?.shown?.let { VTodo.parse(it, clock) } ?: return@withTransaction EditResult.NotFound
            edits.forEach(todo::applyEdit)
            val state = if (task.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
            save(task.copy(local = todo.toIcs(), state = state, uploadError = null, localChangeAt = clock.millis()))
            EditResult.Done(localId)
        }
    }

    /**
     * Renames the category [from] to [to] on every task of the list [listId] that has it, or removes it when [to] is
     * `null` (design D6 of item-details-redesign, spec "Renaming an own category", "Removing an own category"). Open
     * and done tasks change, each as its own pending change, all in one transaction with one rise of the change
     * counter; tasks in conflict keep the category and are counted as left out. The learned place of the category on
     * the list's store links moves along, or is dropped with it, and is not counted (spec store-order "Renaming a
     * category keeps its learned place"); links in conflict are skipped, as learning skips them. A read-only or gone
     * list is refused and nothing changes.
     */
    suspend fun renameCategory(listId: Long, from: String, to: String?): CategoryEditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel()
            ?: return@withTransaction CategoryEditResult.Refused(EditResult.ListGone)
        refusal(list)?.let { return@withTransaction CategoryEditResult.Refused(it) }
        val (links, items) = tasks.forList(listId).map { it.toModel() }
            .filter { it.state != TaskState.DELETED }
            .mapNotNull { task -> task.shown?.let { VTodo.parse(it, clock) }?.let { task to it } }
            .partition { (_, todo) -> todo.isStoreLink }
        val matching = items.filter { (_, todo) -> todo.categories.any { sameCategory(it, from) } }
        val (leftOut, changed) = matching.partition { (task, _) -> task.state == TaskState.CONFLICT }
        changed.forEach { (task, todo) -> todo.categories = replacedCategory(todo.categories, from, to) }
        val moved = links.filter { (task, todo) -> task.state != TaskState.CONFLICT && todo.renameAisle(from, to) }
        (changed + moved).forEach { (task, todo) ->
            val state = if (task.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
            tasks.update(
                task.copy(local = todo.toIcs(), state = state, uploadError = null, localChangeAt = clock.millis())
                    .toEntity(),
            )
        }
        if (changed.isNotEmpty() || moved.isNotEmpty()) status.bumpLocalChangeSeq()
        CategoryEditResult.Done(changed = changed.size, leftOut = leftOut.size)
    }

    /** Deletes the task [localId]: a task never uploaded is gone at once, others are deleted on the next sync. */
    suspend fun delete(localId: Long): EditResult = database.withTransaction {
        val task = tasks.byLocalId(localId)?.toModel()
        val refused = check(task)
        when {
            task == null -> EditResult.NotFound

            refused != null -> refused

            task.state == TaskState.CREATED -> {
                tasks.delete(localId)
                status.bumpLocalChangeSeq()
                EditResult.Done(localId)
            }

            else -> {
                save(
                    task.copy(
                        local = null,
                        state = TaskState.DELETED,
                        uploadError = null,
                        localChangeAt = clock.millis(),
                    ),
                )
                EditResult.Done(localId)
            }
        }
    }

    /**
     * Resolves the conflict of [seen], the task as the user saw it, with [choice] (design D8). Returns `false` and
     * changes nothing when the stored task no longer equals [seen], for example after a sync brought a newer
     * server version; the app then shows the conflict again.
     */
    suspend fun resolve(seen: LocalTask, choice: Resolution): Boolean = database.withTransaction {
        val matches = seen.state == TaskState.CONFLICT && tasks.byLocalId(seen.localId)?.toModel() == seen
        if (matches) {
            val resolved = resolved(seen, choice)
            if (resolved == null) tasks.delete(seen.localId) else tasks.update(resolved.toEntity())
            status.bumpLocalChangeSeq()
        }
        matches
    }

    /** Pending changes and conflicts a logout would lose. */
    suspend fun unsyncedCount(): Int = views.countUnsynced()

    /** Deletes every chosen list, its tasks and the task sync state, for logout. */
    suspend fun clearAll() {
        database.withTransaction {
            tasks.deleteAll()
            lists.deleteAll()
            status.deleteAll()
        }
    }

    /** Why the task may not be edited now, or `null` if it may. */
    private suspend fun check(task: LocalTask?): EditResult? = when {
        task == null || task.state == TaskState.DELETED -> EditResult.NotFound
        task.state == TaskState.CONFLICT -> EditResult.InConflict
        else -> lists.byLocalId(task.listId)?.toModel()?.let(::refusal)
    }

    private suspend fun save(task: LocalTask) {
        tasks.update(task.toEntity())
        status.bumpLocalChangeSeq()
    }

    private companion object {
        /** The conflict as the server's side has it now: gone means deleted there, present means changed there. */
        fun kindOf(seen: LocalTask): TaskConflict? = when {
            seen.server == null && seen.conflict == TaskConflict.BOTH_CHANGED -> TaskConflict.DELETED_ON_SERVER
            seen.server != null && seen.conflict == TaskConflict.DELETED_ON_SERVER -> TaskConflict.BOTH_CHANGED
            else -> seen.conflict
        }

        /** The task after [choice], or `null` when it is to be removed (design D8). */
        fun resolved(seen: LocalTask, choice: Resolution): LocalTask? {
            val serverGone = seen.server == null
            val kind = kindOf(seen)
            val cleared = seen.copy(conflict = null, server = null, serverEtag = null, uploadError = null)
            val onServer = cleared.copy(base = seen.server, baseEtag = seen.serverEtag)
            return when (kind) {
                TaskConflict.DELETED_ON_SERVER -> when (choice) {
                    Resolution.KEEP_MINE -> cleared.copy(base = null, baseEtag = null, state = TaskState.CREATED)
                    Resolution.TAKE_SERVER -> null
                }

                TaskConflict.CHANGED_ON_SERVER_DELETED_HERE -> when {
                    serverGone -> null
                    choice == Resolution.KEEP_MINE -> onServer.copy(local = null, state = TaskState.DELETED)
                    else -> onServer.copy(local = null, state = TaskState.SYNCED)
                }

                else -> when (choice) {
                    Resolution.KEEP_MINE -> onServer.copy(state = TaskState.CHANGED)
                    Resolution.TAKE_SERVER -> onServer.copy(local = null, state = TaskState.SYNCED)
                }
            }
        }
    }
}

/** Applies [edit] to this task. */
private fun VTodo.applyEdit(edit: TaskEdit) {
    when (edit) {
        is TaskEdit.Rename -> summary = edit.summary

        is TaskEdit.SetCategories -> categories = edit.categories

        is TaskEdit.SetQuantity -> quantity = edit.quantity

        TaskEdit.Complete -> complete()

        is TaskEdit.CompleteIn -> {
            complete()
            // A location another app wrote stays (design D3 of store-detection).
            if (storeRecordable) {
                recordStore(edit.store.id, edit.store.location, GeoPosition(edit.store.latitude, edit.store.longitude))
            }
        }

        TaskEdit.Reopen -> {
            reopen()
            clearStore()
        }

        is TaskEdit.Reuse -> reuse(edit)

        is TaskEdit.AddToAisle -> addToAisle(edit.category, edit.place)
    }
}

/**
 * Applies [edit] to this task: open again without the store it was bought in, the new quantity, and the category
 * where there is none.
 */
private fun VTodo.reuse(edit: TaskEdit.Reuse) {
    reopen()
    clearStore()
    quantity = edit.quantity
    if (categories.isEmpty() && edit.category != null) categories = listOf(edit.category)
}

/** Why tasks of [list] may not be edited now, or `null` if they may. */
internal fun refusal(list: LocalTaskList): EditResult? = when {
    list.state == TaskListState.GONE -> EditResult.ListGone
    !list.writable -> EditResult.ReadOnly
    else -> null
}

/** The address of the task with [uid] in this list. */
internal fun LocalTaskList.taskHref(uid: String): String =
    TaskList(href.toHttpUrl(), name, color, ctag, null, writable).taskHref(uid).toString()
