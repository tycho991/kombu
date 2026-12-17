package io.github.tycho991.kombu.data.tasks

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.db.toEntity
import io.github.tycho991.kombu.data.tasks.db.toModel
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The outcome of choosing or creating the chore list. */
sealed interface ChoreListResult {
    /** [list] is the chore list now. */
    data class Chosen(val list: LocalTaskList) : ChoreListResult

    /**
     * The current chore list has [count] pending changes or conflicts; nothing changed on the device. A list
     * [created] on the server before is chosen when the user confirms.
     */
    data class NeedsConfirmation(val count: Int, val created: TaskList? = null) : ChoreListResult

    /** The list is used for shopping and cannot be the chore list. */
    data object UsedForShopping : ChoreListResult

    /** The server could not be asked; nothing changed. */
    data class Failed(val error: NextcloudError) : ChoreListResult
}

/**
 * Which task list Kombu uses for chores on this device: at most one, chosen like the plan calendar (spec
 * household-chores "Choosing the chore list" and "Changing the chore list asks first", design D1). The list is synced
 * like every chosen list.
 */
class ChoreListRepository(private val database: KombuDatabase, private val api: TaskListsApi) {
    private val lists = database.taskListDao()
    private val tasks = database.taskDao()
    private val views = database.taskViewDao()

    /** The chore list, or `null` when none is chosen. */
    fun list(): Flow<LocalTaskList?> =
        lists.observeWithPurpose(TaskListPurpose.CHORES).map { rows -> rows.firstOrNull()?.toModel() }

    /** The account's task lists from the server, each marked by what a chosen one is used for; needs the network. */
    suspend fun availableLists(): NextcloudResult<List<AvailableList>> = availableTaskLists(api, lists.all())

    /**
     * Uses [list] as the chore list. The tasks of a former chore list are removed from the device; when it has
     * pending changes or conflicts, only after the user [confirmed]. A list used for shopping is refused.
     */
    suspend fun choose(list: TaskList, confirmed: Boolean = false): ChoreListResult = database.withTransaction {
        val href = list.href.toString()
        val existing = lists.byHref(href)?.toModel()
        val current = currentList()
        val unsynced = current?.let { views.countUnsynced(it.localId) } ?: 0
        when {
            existing?.purpose == TaskListPurpose.SHOPPING -> ChoreListResult.UsedForShopping

            existing != null -> ChoreListResult.Chosen(existing)

            current != null && unsynced > 0 && !confirmed -> ChoreListResult.NeedsConfirmation(unsynced)

            else -> {
                current?.let { remove(it.localId) }
                val chosen = LocalTaskList(
                    href = href,
                    name = list.name,
                    color = list.color,
                    writable = list.writable,
                    purpose = TaskListPurpose.CHORES,
                    owned = list.owned,
                    ownerName = list.ownerName,
                    sharedByMe = list.sharedByMe,
                )
                ChoreListResult.Chosen(chosen.copy(localId = lists.insert(chosen.toEntity())))
            }
        }
    }

    /**
     * Creates a list named [name] in Nextcloud and uses it as the chore list. Nothing is created without network,
     * nor while the current chore list has pending changes and the user has not [confirmed] to drop them.
     */
    suspend fun create(name: String, confirmed: Boolean = false): ChoreListResult {
        val unsynced = currentList()?.let { views.countUnsynced(it.localId) } ?: 0
        if (unsynced > 0 && !confirmed) return ChoreListResult.NeedsConfirmation(unsynced)
        return when (val result = api.createTaskList(name)) {
            is NextcloudResult.Failure -> ChoreListResult.Failed(result.error)
            is NextcloudResult.Success -> choose(result.value, confirmed = true)
        }
    }

    /**
     * Stops using the chore list and removes its local tasks; the list on the server stays as it is. With pending
     * changes or conflicts it is removed only when [confirmed]; otherwise their number is returned.
     */
    suspend fun stopUsing(confirmed: Boolean = false): StopResult = database.withTransaction {
        val current = currentList()
        val unsynced = current?.let { views.countUnsynced(it.localId) } ?: 0
        if (unsynced > 0 && !confirmed) {
            StopResult.NeedsConfirmation(unsynced)
        } else {
            current?.let { remove(it.localId) }
            StopResult.Stopped
        }
    }

    private suspend fun currentList(): LocalTaskList? =
        lists.withPurpose(TaskListPurpose.CHORES).firstOrNull()?.toModel()

    private suspend fun remove(listId: Long) {
        tasks.deleteForList(listId)
        lists.delete(listId)
    }
}
