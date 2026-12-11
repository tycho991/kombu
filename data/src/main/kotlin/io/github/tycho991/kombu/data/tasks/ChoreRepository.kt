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
import io.github.tycho991.kombu.caldavclient.isAnytime
import io.github.tycho991.kombu.caldavclient.isCompletionEntry
import io.github.tycho991.kombu.caldavclient.months
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.CatalogRoom
import io.github.tycho991.kombu.chores.ChoreSchedule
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.time.Clock
import java.time.Duration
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
     * room the chores with an urgency, the most urgent first, then the anytime chores by name, then its open one-off
     * tasks (spec "Rooms with progress").
     */
    fun rooms(listId: Long, today: LocalDate): Flow<List<ChoreRoom>> = combine(
        views.choresOf(listId),
        views.lastDoneOf(listId),
    ) { rows, lastDone ->
        val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
        val zone = zone()
        val lastDay = lastDone.associate { it.uid to Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() }
        val byName = Comparator<Chore> { a, b -> collator.compare(a.name, b.name) }
        rows.map { it.toChore(today, lastDay[it.uid]) }
            .filterNot { it.oneOff && it.completed }
            .groupBy { it.room }
            .map { (room, chores) ->
                val (regular, rest) = chores.partition { it.urgency != null }
                val (anytime, oneOff) = rest.partition { it.anytime }
                val sorted = regular.sortedWith(compareByDescending<Chore> { it.urgency?.value }.then(byName))
                ChoreRoom(
                    room,
                    sorted + anytime.sortedWith(byName) + oneOff,
                    RoomProgress.of(regular.mapNotNull { it.urgency }),
                )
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

    /** Adds a chore with [values] to the chore list [listId]; without a due date it gets the one of [defaultDue]. */
    suspend fun add(listId: Long, values: ChoreValues): EditResult = database.withTransaction {
        val list = lists.byLocalId(listId)?.toModel() ?: return@withTransaction EditResult.NotFound
        refusal(list)?.let { return@withTransaction it }
        val localId = insertChore(list, values, values.due ?: defaultDue(null, null, values.schedule, today()))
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
     * Changes the chore [localId] to [values]. Without a due date in [values], the chore gets the one of
     * [defaultDue], so a new interval moves its due date (spec "Editing and deleting a chore"). A one-off task becomes
     * a chore.
     */
    suspend fun change(localId: Long, values: ChoreValues): EditResult = database.withTransaction {
        val task = tasks.byLocalId(localId)?.toModel()
        refusalOf(task)?.let { return@withTransaction it }
        val todo = task?.shown?.let { VTodo.parse(it, clock) } ?: return@withTransaction EditResult.NotFound
        val zone = zone()
        val oldDue = todo.dueDate(zone)
        val due = values.due ?: defaultDue(todo.choreSchedule(), oldDue, values.schedule, today())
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
     * Ticks off the chore or one-off task [localId] by [person] now (spec "Ticking off a chore", design D5 of
     * household-chores and D6 of fixed-month-and-anytime-chores): a new completion entry, and for a chore the due
     * date by its schedule from today, for a one-off task its completion, in one transaction. An anytime chore is not
     * written: [Tick.after] equals [Tick.before].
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
        val schedule = todo.choreSchedule()
        val after = if (schedule == ChoreSchedule.Anytime) {
            task
        } else {
            val due = schedule?.nextAfter(today())
            if (due != null) todo.setDueDate(due, zone()) else todo.complete(now)
            save(task, todo, dueFromTick = due != null)
        }
        val completion = LocalTask(
            listId = task.listId,
            href = list.taskHref(entryUid),
            local = entry.toIcs(),
            state = TaskState.CREATED,
            localChangeAt = clock.millis(),
        )
        val completionId = tasks.insert(completion.toEntity())
        // The new entry is a change of its own: a running sync must learn of it, also when the chore was not written.
        status.bumpLocalChangeSeq()
        TickResult.Done(Tick(before = task, after = after, completionId = completionId))
    }

    /**
     * What ticking off the chore with the unique id [uid] in the chore list [listId] for a scanned tag would give,
     * without storing anything (spec chore-tags, design D3 of chores-by-tag): [ScanResult.Ready] with the chore when
     * it can be ticked off, so that the user is asked first, or why not.
     */
    suspend fun checkScan(listId: Long, uid: String): ScanResult = database.withTransaction {
        val chore = scannedChore(listId, uid) ?: return@withTransaction ScanResult.NotInList
        val newest = views.newestCompletionOf(listId, uid)
        justDone(chore, newest)
            ?: refusalOf(chore.toModel())?.let { ScanResult.Refused(chore.summary, it) }
            ?: ScanResult.Ready(chore.toChore(today(), newest?.completedAt?.let(::dayOf)))
    }

    /**
     * Ticks off the chore with the unique id [uid] in the chore list [listId] by [person] for a confirmed scan (spec
     * chore-tags, design D3 of chores-by-tag), unless its newest completion, by anyone, is less than [JUST_DONE]
     * old, also when that completion arrived after [checkScan]. A one-off task counts as not in the list, since only
     * chores have tags.
     */
    suspend fun scan(listId: Long, uid: String, person: DonePerson?): ScanResult = database.withTransaction {
        val chore = scannedChore(listId, uid) ?: return@withTransaction ScanResult.NotInList
        justDone(chore, views.newestCompletionOf(listId, uid))
            ?: when (val result = tick(chore.localId, person)) {
                is TickResult.Done -> ScanResult.Done(chore.summary, result.tick)
                is TickResult.Refused -> ScanResult.Refused(chore.summary, result.reason)
            }
    }

    /** The open chore with the unique id [uid] in the chore list [listId]; `null` also for a one-off task. */
    private suspend fun scannedChore(listId: Long, uid: String): TaskEntity? =
        views.choreByUid(listId, uid)?.takeIf { entity ->
            entity.toModel().shown?.let { VTodo.parse(it, clock) }?.choreSchedule() != null
        }

    /** [ScanResult.JustDone] when the [newest] completion of [chore] is less than [JUST_DONE] old. */
    private fun justDone(chore: TaskEntity, newest: TaskEntity?): ScanResult? {
        val doneAt = newest?.completedAt?.let(Instant::ofEpochMilli) ?: return null
        return if (doneAt > clock.instant().minus(JUST_DONE)) {
            ScanResult.JustDone(chore.summary, newest.doneBy, newest.doneByName, doneAt)
        } else {
            null
        }
    }

    private fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate()

    /** Whether the chore list [listId] has an open chore or one-off task in the room [name] (spec chore-tags). */
    suspend fun hasRoom(listId: Long, name: String): Boolean =
        views.categoriesOf(listId).any { it.split('\n').firstOrNull { room -> room.isNotEmpty() } == name }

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
            // The tick of an anytime chore left the chore alone, so there is nothing to restore.
            tick.after == tick.before ->
                chore != null && chore.state != TaskState.DELETED && chore.state != TaskState.CONFLICT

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
        // An anytime chore holds nothing of the tick; it may have become one through a sync since.
        val schedule = todo.choreSchedule()
        if (schedule != ChoreSchedule.Anytime) {
            when {
                schedule != null -> todo.setDueDate(earlier.dueDate(zone()), zone())
                earlier.completed == null -> todo.reopen()
            }
            save(chore, todo, dueFromTick = false)
        }
        return true
    }

    private fun today(): LocalDate = LocalDate.now(clock.withZone(zone()))

    /** Constants of scanning tags. */
    companion object {
        /** How long after a completion a scan of the same chore records nothing (spec chore-tags). */
        val JUST_DONE: Duration = Duration.ofMinutes(10)
    }

    private suspend fun insertChore(list: LocalTaskList, values: ChoreValues, due: LocalDate?): Long {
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

/**
 * Writes [values] into this task, with [due] as its due date; the schedule's properties as [ChoreSchedule.write]
 * gives them, and no due date for an anytime chore (design D6 of fixed-month-and-anytime-chores).
 */
private fun VTodo.applyValues(values: ChoreValues, due: LocalDate?, zone: ZoneId) {
    summary = values.name
    categories = listOfNotNull(values.room?.takeIf(String::isNotBlank)) + categories.drop(1)
    val stored = values.schedule.write()
    interval = stored.interval
    months = stored.months
    isAnytime = stored.anytime
    effort = values.effort.format()
    setDueDate(due.takeIf { values.schedule != ChoreSchedule.Anytime }, zone)
}

/** The chore of this row on [today], last done on [lastDone]. */
private fun TaskEntity.toChore(today: LocalDate, lastDone: LocalDate?): Chore {
    val schedule = ChoreSchedule.read(choreInterval, choreMonths, choreAnytime)
    val due = dueDay?.let(LocalDate::ofEpochDay)
    return Chore(
        localId = localId,
        listId = listId,
        name = summary,
        room = categories.split('\n').firstOrNull { it.isNotEmpty() },
        schedule = schedule,
        effort = Effort.parse(effort),
        due = due,
        urgency = schedule?.let { Urgency.of(due, it, today) },
        completed = completed,
        state = state,
        conflict = conflict,
        uploadError = uploadError,
        lastDone = lastDone,
        uid = uid.orEmpty(),
    )
}
