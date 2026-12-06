package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.caldavclient.RelationType
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addRelation
import io.github.tycho991.kombu.caldavclient.donePerson
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.CatalogRoom
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.Completion
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.RoomProgress
import io.github.tycho991.kombu.chores.Urgency
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskEntity
import io.github.tycho991.kombu.data.tasks.db.bumpLocalChangeSeq
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The chores of the chore list on the device (spec household-chores, design D5 and D10): rooms with progress, ticking
 * off with undo, and editing, each in one transaction that raises the task change counter, so a sync uploads it. The
 * tasks sync like every chosen list's.
 */
// The repository is the one entry point to the local chores; each function is one use case of the household area,
// and splitting it would scatter the transactions that keep a chore and its completion consistent.
@Suppress("TooManyFunctions")
class ChoreRepository(
    private val database: KombuDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()
    private val views = database.taskViewDao()
    private val status = database.taskSyncStatusDao()
    private val plainTasks = TaskRepository(database, clock, newUid)

    /**
     * The rooms of the chore list [listId] on [today], sorted by name with the tasks without a room last; in each
     * room the chores, the most urgent first, then its open one-off tasks (spec "Rooms with progress").
     */
    fun rooms(listId: Long, today: LocalDate): Flow<List<ChoreRoom>> = views.choresOf(listId).map { rows ->
        val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
        rows.map { it.toChore(today) }
            .filterNot { it.oneOff && it.completed }
            .groupBy { it.room }
            .map { (room, chores) ->
                val (regular, oneOff) = chores.partition { !it.oneOff }
                val sorted = regular.sortedWith(
                    compareByDescending<Chore> { it.urgency?.value }.thenComparator { a, b ->
                        collator.compare(a.name, b.name)
                    },
                )
                ChoreRoom(room, sorted + oneOff, RoomProgress.of(regular.mapNotNull { it.urgency }))
            }
            .sortedWith { a, b ->
                when {
                    a.name == null -> if (b.name == null) 0 else 1
                    b.name == null -> -1
                    else -> collator.compare(a.name, b.name)
                }
            }
    }

    /** The completions recorded in the chore list [listId], for the fairness view. */
    fun completions(listId: Long): Flow<List<Completion>> = views.completionsOf(listId).map { rows ->
        rows.mapNotNull { row ->
            row.completedAt?.let {
                Completion(row.doneBy, row.doneByName, Instant.ofEpochMilli(it), Effort.parse(row.effort))
            }
        }
    }

    /** Adds a chore with [values] to the chore list [listId]; without a due date it is due one interval from today. */
    suspend fun add(listId: Long, values: ChoreValues): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val localId = insertChore(list, values, values.due ?: values.interval.next(today()))
        status.bumpLocalChangeSeq()
        EditResult.Done(localId)
    }

    /**
     * Adds the chores of the catalog [rooms] to the chore list [listId], each due half an interval from today (spec
     * "Starting from the catalog", design D13), in one transaction.
     */
    suspend fun startFromCatalog(listId: Long, rooms: List<CatalogRoom>): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val today = today()
        rooms.flatMap { it.chores }.forEach { chore ->
            val values = ChoreValues(chore.name, chore.room, chore.interval, chore.effort, due = null)
            insertChore(list, values, chore.interval.halfFrom(today))
        }
        status.bumpLocalChangeSeq()
        EditResult.Done(0)
    }

    /**
     * Changes the chore [localId] to [values]. Without a due date in [values], the chore keeps the day it was last
     * done, so a new interval moves its due date (spec "Editing and deleting a chore"). A one-off task becomes a
     * chore.
     */
    suspend fun change(localId: Long, values: ChoreValues): EditResult = database.withTransaction {
        val task = tasks.byLocalId(localId)?.toModel()
        refusalOf(task)?.let { return@withTransaction it }
        val todo = task?.shown?.let { VTodo.parse(it, clock) } ?: return@withTransaction EditResult.NotFound
        val zone = zone()
        val oldInterval = ChoreInterval.parse(todo.interval)
        val oldDue = todo.dueDate(zone)
        val due = values.due ?: when {
            // The same interval keeps the due date: going back to the day last done and forth again can move a
            // monthly chore's day, as from 31 March to 28 March.
            oldDue != null && oldInterval == values.interval -> oldDue

            oldInterval != null && oldDue != null -> values.interval.next(oldInterval.lastDone(oldDue))

            else -> oldDue ?: values.interval.next(today())
        }
        todo.applyValues(values, due, zone)
        val dueChanged = due != oldDue
        save(task, todo, dueFromTick = task.dueFromTick && !dueChanged)
        EditResult.Done(localId)
    }

    /** Whether the chore list [listId] holds changes that are not uploaded yet, as an undo after a sync leaves. */
    suspend fun hasPending(listId: Long): Boolean = tasks.forList(listId).any { it.toModel().state in PENDING }

    /** Deletes the chore [localId]; its completion entries stay (spec "Editing and deleting a chore"). */
    suspend fun delete(localId: Long): EditResult = plainTasks.delete(localId)

    /**
     * Renames the room [from] of the chore list [listId] to [to]: the first category of each of its chores and one-off
     * tasks changes, each as its own pending change, in one transaction. Tasks in conflict keep their room. Returns
     * the number of changed tasks.
     */
    suspend fun renameRoom(listId: Long, from: String?, to: String): Int = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction 0
        if (refusal(list) != null) return@withTransaction 0
        val renamed = tasks.forList(listId).map { it.toModel() }.filter { task ->
            task.state != TaskState.DELETED && task.state != TaskState.CONFLICT
        }.mapNotNull { task ->
            val todo = task.shown?.let { VTodo.parse(it, clock) }
            todo?.takeIf { !it.isCompletionEntry && it.categories.firstOrNull() == from }?.let { task to it }
        }
        renamed.forEach { (task, todo) ->
            todo.categories = listOf(to) + todo.categories.drop(1)
            save(task, todo, dueFromTick = task.dueFromTick)
        }
        renamed.size
    }

    /**
     * Ticks off the chore or one-off task [localId] by [person] now (spec "Ticking off a chore", design D5): a new
     * completion entry, and for a chore the due date one interval from today, for a one-off task its completion, in
     * one transaction.
     */
    suspend fun tick(localId: Long, person: DonePerson?): TickResult = database.withTransaction {
        val task = tasks.byLocalId(localId)?.toModel()
        refusalOf(task)?.let { return@withTransaction TickResult.Refused(it) }
        val todo = task?.shown?.let { VTodo.parse(it, clock) }
        val uid = todo?.uid ?: return@withTransaction TickResult.Refused(EditResult.NotFound)
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val list = checkNotNull(lists.byLocalId(task.listId)).toModel()
        val entryUid = newUid()
        val entry = VTodo.new(entryUid, todo.summary.orEmpty(), clock).apply {
            complete(now)
            addRelation(uid, RelationType.SIBLING)
            isCompletionEntry = true
            donePerson = person
            effort = Effort.parse(todo.effort).format()
        }
        val interval = ChoreInterval.parse(todo.interval)
        if (interval != null) todo.setDueDate(interval.next(today()), zone()) else todo.complete(now)
        val after = save(task, todo, dueFromTick = interval != null)
        val completion = LocalTask(
            listId = task.listId,
            href = list.taskHref(entryUid),
            local = entry.toIcs(),
            state = TaskState.CREATED,
            localChangeAt = clock.millis(),
        )
        TickResult.Done(Tick(before = task, after = after, completionId = tasks.insert(completion.toEntity())))
    }

    /**
     * Undoes [tick] (design D5): its completion entry goes, and the chore gets back its state before the tick, or,
     * when it changed since, for example through a sync, its earlier due date or open state as a new change.
     * Returns `false` when the chore is gone or in conflict; the completion entry goes anyway.
     */
    suspend fun undo(tick: Tick): Boolean = database.withTransaction {
        tasks.byLocalId(tick.completionId)?.toModel()?.let { completion ->
            when (completion.state) {
                TaskState.CREATED -> tasks.delete(completion.localId)
                TaskState.DELETED, TaskState.CONFLICT -> Unit
                else -> tasks.update(completion.copy(local = null, state = TaskState.DELETED).toEntity())
            }
        }
        val chore = tasks.byLocalId(tick.after.localId)?.toModel()
        val restored = when {
            chore == tick.after -> {
                tasks.update(tick.before.toEntity())
                true
            }

            chore == null || chore.state == TaskState.DELETED || chore.state == TaskState.CONFLICT -> false

            else -> restoreEarlier(chore, tick.before)
        }
        status.bumpLocalChangeSeq()
        restored
    }

    private suspend fun restoreEarlier(chore: LocalTask, before: LocalTask): Boolean {
        val todo = chore.shown?.let { VTodo.parse(it, clock) }
        val earlier = before.shown?.let { VTodo.parse(it, clock) }
        if (todo == null || earlier == null) return false
        if (todo.interval != null) {
            todo.setDueDate(earlier.dueDate(zone()), zone())
        } else if (earlier.completed == null) {
            todo.reopen()
        }
        save(chore, todo, dueFromTick = false)
        return true
    }

    private fun today(): LocalDate = LocalDate.now(clock.withZone(zone()))

    private suspend fun insertChore(list: LocalTaskList, values: ChoreValues, due: LocalDate): Long {
        val uid = newUid()
        val todo = VTodo.new(uid, values.name, clock).apply { applyValues(values, due, zone()) }
        val task = LocalTask(
            listId = list.localId,
            href = list.taskHref(uid),
            local = todo.toIcs(),
            state = TaskState.CREATED,
            localChangeAt = clock.millis(),
        )
        return tasks.insert(task.toEntity())
    }

    /** Stores [todo] as the pending change of [task] and returns the stored task. */
    private suspend fun save(task: LocalTask, todo: VTodo, dueFromTick: Boolean): LocalTask {
        val state = if (task.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
        val saved = task.copy(
            local = todo.toIcs(),
            state = state,
            uploadError = null,
            localChangeAt = clock.millis(),
            dueFromTick = dueFromTick,
        )
        tasks.update(saved.toEntity())
        status.bumpLocalChangeSeq()
        return saved
    }

    /** Why [task] may not be edited now, or `null` if it may. */
    private suspend fun refusalOf(task: LocalTask?): EditResult? = when {
        task == null || task.state == TaskState.DELETED -> EditResult.NotFound
        task.state == TaskState.CONFLICT -> EditResult.InConflict
        else -> lists.byLocalId(task.listId)?.toModel()?.let(::refusal)
    }
}

/** The states of tasks with changes to upload. */
private val PENDING = setOf(TaskState.CREATED, TaskState.CHANGED, TaskState.DELETED)

/** Writes [values] into this task, with [due] as its due date. */
private fun VTodo.applyValues(values: ChoreValues, due: LocalDate, zone: ZoneId) {
    summary = values.name
    categories = listOfNotNull(values.room?.takeIf(String::isNotBlank)) + categories.drop(1)
    interval = values.interval.format()
    effort = values.effort.format()
    setDueDate(due, zone)
}

/** The chore of this row on [today]. */
private fun TaskEntity.toChore(today: LocalDate): Chore {
    val interval = ChoreInterval.parse(choreInterval)
    val due = dueDay?.let(LocalDate::ofEpochDay)
    return Chore(
        localId = localId,
        listId = listId,
        name = summary,
        room = categories.split('\n').firstOrNull { it.isNotEmpty() },
        interval = interval,
        effort = Effort.parse(effort),
        due = due,
        urgency = interval?.let { Urgency.of(due, it, today) },
        completed = completed,
        state = state,
        conflict = conflict,
        uploadError = uploadError,
    )
}
