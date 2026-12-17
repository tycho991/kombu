package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskListEntity
import io.github.tycho991.kombu.data.tasks.db.problemOrNull
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** The account's task lists on the server, as choosing lists needs them. */
interface TaskListsApi {
    /** Every task list of the account. */
    suspend fun taskLists(): NextcloudResult<List<TaskList>>

    /** Creates a task list named [name]. */
    suspend fun createTaskList(name: String): NextcloudResult<TaskList>
}

/** [TaskListsApi] through [CalDavClient] for the signed-in account; without one, calls fail as unauthorized. */
class CalDavTaskListsApi(
    private val client: CalDavClient,
    private val credentials: suspend () -> NextcloudCredentials?,
) : TaskListsApi {
    override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
        credentials()?.let { client.taskLists(it) } ?: NextcloudResult.Failure(NextcloudError.Unauthorized)

    override suspend fun createTaskList(name: String): NextcloudResult<TaskList> =
        credentials()?.let { client.createTaskList(it, name) } ?: NextcloudResult.Failure(NextcloudError.Unauthorized)
}

/**
 * A task list of the account and whether Kombu uses it on this device: [chosen] for shopping, and [usedFor] the
 * purpose of a chosen list, `null` when it is not chosen (design D1 of household-chores).
 */
data class AvailableList(val list: TaskList, val chosen: Boolean, val usedFor: TaskListPurpose? = null)

/** The outcome of [TaskListRepository.stopUsing]. */
sealed interface StopResult {
    /** The list and its local tasks are gone from the device. */
    data object Stopped : StopResult

    /** The list has [count] pending changes or conflicts; nothing was removed. */
    data class NeedsConfirmation(val count: Int) : StopResult
}

/**
 * One chosen list with the counts the shopping list shows (design D10 of task-sync): [refused] counts the changes the
 * server refused, deletions included, which are not conflicts.
 */
data class ListStatus(
    val list: LocalTaskList,
    val open: Int,
    val pending: Int,
    val conflicts: Int,
    val refused: Int = 0,
)

/** The state of the task sync. */
data class TaskSyncStatus(val lastSuccessAt: Long?, val problem: SyncProblem?, val lists: List<ListStatus>)

/**
 * Which task lists Kombu uses on this device (design D3 of task-sync). The choice is the set of stored lists;
 * other lists of the account are never downloaded.
 */
class TaskListRepository(private val database: KombuDatabase, private val api: TaskListsApi) {
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()
    private val views = database.taskViewDao()
    private val status = database.taskSyncStatusDao()

    /** The lists chosen for [purpose], by name; the shopping lists by default (design D1 of household-chores). */
    fun lists(purpose: TaskListPurpose = TaskListPurpose.SHOPPING): Flow<List<LocalTaskList>> =
        lists.observeWithPurpose(purpose).map { rows -> rows.map { it.toModel() } }

    /**
     * The account's task lists from the server, each marked whether it is chosen for shopping and what a chosen one
     * is used for; needs the network.
     */
    suspend fun availableLists(): NextcloudResult<List<AvailableList>> = availableTaskLists(api, lists.all())

    /**
     * Uses [list] as a shopping list from now on; the next sync downloads its tasks. Choosing a chosen list changes
     * nothing, also when it is the chore list.
     */
    suspend fun choose(list: TaskList): LocalTaskList = database.withTransaction {
        val href = list.href.toString()
        lists.byHref(href)?.toModel() ?: LocalTaskList(
            href = href,
            name = list.name,
            color = list.color,
            writable = list.writable,
            owned = list.owned,
            ownerName = list.ownerName,
            sharedByMe = list.sharedByMe,
        ).let { it.copy(localId = lists.insert(it.toEntity())) }
    }

    /** Creates a list named [name] in Nextcloud and uses it; without network nothing is created. */
    suspend fun createList(name: String): NextcloudResult<LocalTaskList> {
        val result = api.createTaskList(name)
        return when (result) {
            is NextcloudResult.Failure -> result
            is NextcloudResult.Success -> NextcloudResult.Success(choose(result.value))
        }
    }

    /**
     * Stops using the list [listId] and removes its local tasks; the list on the server stays as it is. A list with
     * pending changes or conflicts is removed only when [confirmed]; otherwise their number is returned.
     */
    suspend fun stopUsing(listId: Long, confirmed: Boolean = false): StopResult = database.withTransaction {
        val unsynced = views.countUnsynced(listId)
        if (unsynced > 0 && !confirmed) {
            StopResult.NeedsConfirmation(unsynced)
        } else {
            tasks.deleteForList(listId)
            lists.delete(listId)
            StopResult.Stopped
        }
    }

    /** The last successful task sync, the current problem and the counts per chosen list. */
    fun status(): Flow<TaskSyncStatus> = combine(
        status.observe(),
        lists.observeAll(),
        views.counts(),
    ) { row, all, counts ->
        val byList = counts.associateBy { it.listId }
        TaskSyncStatus(
            lastSuccessAt = row?.lastSuccessAt,
            problem = row?.problemOrNull(),
            lists = all.map { list ->
                val count = byList[list.localId]
                ListStatus(
                    list.toModel(),
                    count?.open ?: 0,
                    count?.pending ?: 0,
                    count?.conflicts ?: 0,
                    count?.refused ?: 0,
                )
            },
        )
    }
}

/** The account's task lists from [api], each marked by the purpose of the [chosen] list with its address. */
internal suspend fun availableTaskLists(
    api: TaskListsApi,
    chosen: List<TaskListEntity>,
): NextcloudResult<List<AvailableList>> = when (val result = api.taskLists()) {
    is NextcloudResult.Failure -> result

    is NextcloudResult.Success -> {
        val purposes = chosen.associate { it.href to it.purpose }
        NextcloudResult.Success(
            result.value.map { list ->
                val purpose = purposes[list.href.toString()]
                AvailableList(list, chosen = purpose == TaskListPurpose.SHOPPING, usedFor = purpose)
            },
        )
    }
}
