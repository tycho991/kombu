package io.github.tycho991.kombu.data.tasks

/** Whether a chosen list is still among the account's task lists (design D2 of task-sync). */
enum class TaskListState {
    /** The list is on the server and syncs. */
    ACTIVE,

    /** The list is no longer among the account's task lists; pending work waits for the user. */
    GONE,
}

/** The sync state of one task. */
enum class TaskState {
    /** Equal to the last synced server version. */
    SYNCED,

    /** Created here, not uploaded yet. */
    CREATED,

    /** Changed here, not uploaded yet. */
    CHANGED,

    /** Deleted here, not deleted on the server yet. */
    DELETED,

    /** Changed on both sides in a way that needs the user's decision. */
    CONFLICT,
}

/** Why a task is in conflict. */
enum class TaskConflict {
    /** The same property was changed differently here and on the server. */
    BOTH_CHANGED,

    /** Changed here, deleted on the server. */
    DELETED_ON_SERVER,

    /** Changed on the server, deleted here. */
    CHANGED_ON_SERVER_DELETED_HERE,
}

/** Why the server refused to take a pending change. */
enum class TaskUploadError {
    /** The account may only read the list. */
    READ_ONLY,
}

/** What a chosen list is used for (design D1 of household-chores). */
enum class TaskListPurpose {
    /** A shopping list; every list chosen before the chores existed. */
    SHOPPING,

    /** The chore list; Kombu uses at most one. */
    CHORES,
}

/** What a task of a list is, read from its shown version (design D4 and D10 of household-chores). */
enum class TaskKind {
    /** A chore: a task with a schedule, a readable `X-KOMBU-INTERVAL` or `X-KOMBU-MONTHS`, or `X-KOMBU-ANYTIME`. */
    CHORE,

    /** The entry of a completion: a task with `X-KOMBU-DONE`. */
    DONE,

    /** Any other task, such as a shopping item or a one-off task. */
    ONE_OFF,

    /** The link of a store to a shopping list: a task with `X-KOMBU-STORE-LINK` (design D2 of store-detection). */
    STORE,
}

/** A task list the user chose, as stored on the device. */
data class LocalTaskList(
    val localId: Long = 0,
    /** The list's address on the server. */
    val href: String,
    val name: String?,
    /** The color as ARGB, or `null`. */
    val color: Int?,
    val writable: Boolean,
    /** The change tag of the last complete pull, or `null` before the first one. */
    val ctag: String? = null,
    val state: TaskListState = TaskListState.ACTIVE,
    /** What the list is used for. */
    val purpose: TaskListPurpose = TaskListPurpose.SHOPPING,
    /** Whether the account owns the list, as at the last sync or choice (design D4 of shared-list-names). */
    val owned: Boolean = true,
    /** The owner's display name for a list another account owns, or `null` when unknown. */
    val ownerName: String? = null,
    /** Whether the account owns the list and has shared it with another account or group. */
    val sharedByMe: Boolean = false,
)

/**
 * One task of a chosen list, as stored on the device: the last synced version [base] with its [baseEtag], the
 * pending local version [local] and, in a conflict, the [server] version. Versions are iCalendar text.
 */
data class LocalTask(
    val localId: Long = 0,
    val listId: Long,
    /** The task's address on the server, known from the start (`<uid>.ics` in its list). */
    val href: String,
    val base: String? = null,
    val baseEtag: String? = null,
    val local: String? = null,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val server: String? = null,
    val serverEtag: String? = null,
    val uploadError: TaskUploadError? = null,
    val localChangeAt: Long? = null,
    /**
     * Whether the pending change moved a chore's due date by ticking it off, so that the merge lets the later due
     * date win (design D7 of household-chores); cleared by any other edit of the due date and by the upload.
     */
    val dueFromTick: Boolean = false,
) {
    /** The version the app shows: the local one if there is one, else the synced one. */
    val shown: String? get() = local ?: base

    /** Whether the task has work for the user or the next upload. */
    val unsynced: Boolean get() = state != TaskState.SYNCED
}

/**
 * One task as the shopping list shows it (design D2 of shopping-list): the fields extracted from the shown version,
 * so that screens never parse iCalendar text, and the sync markers.
 */
data class ShoppingItem(
    val localId: Long,
    val listId: Long,
    /** The item's name; empty when the task has no summary. */
    val summary: String,
    /** The item's categories in their written order. */
    val categories: List<String>,
    val completed: Boolean,
    /** When the item was ticked off (epoch milliseconds), or `null` when not completed or not recorded. */
    val completedAt: Long?,
    val state: TaskState,
    val conflict: TaskConflict? = null,
    val uploadError: TaskUploadError? = null,
    /** The item's quantity as stored, such as `500 g`, or `null` without one (design D3 of shopping-quantities). */
    val quantity: String? = null,
) {
    /** The category the shopping list groups the item by: its first one. */
    val category: String? get() = categories.firstOrNull()

    /** Whether a change of the item waits for upload. */
    val pending: Boolean get() = state == TaskState.CREATED || state == TaskState.CHANGED
}

/**
 * One tick-off of the purchase history (spec "Purchase history" of shopping-list, design D4 of thumb-reach-layout):
 * the item's [name] as stored, the time [boughtAt] in epoch milliseconds and the item's [quantity] as stored at the
 * tick-off, or `null` without one (design D3 of smarter-quantities).
 */
data class Purchase(val name: String, val boughtAt: Long, val quantity: String? = null)
