package io.github.tycho991.kombu.ui.household

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** A scanned tag for the household area to act on (spec chore-tags, design D3 of chores-by-tag). */
sealed interface TagRequest {
    /** Tick off the chore whose task has [uid]. */
    data class Chore(val uid: String) : TagRequest

    /** Open the room [name]. */
    data class Room(val name: String) : TagRequest

    /** Say that the tag cannot be read. */
    data object Unknown : TagRequest
}

/**
 * Hands a scanned tag from the link handler to the household area, which takes it exactly once (design D3 of
 * chores-by-tag). A newer scan replaces one not taken yet.
 */
class HouseholdRequests {
    private val request = MutableStateFlow<TagRequest?>(null)

    /** The request not taken yet, or `null`. */
    val pending: StateFlow<TagRequest?> = request.asStateFlow()

    /** Leaves [tag] for the household area. */
    fun send(tag: TagRequest) {
        request.value = tag
    }

    /** The pending request, which is then gone, or `null` when there is none. */
    fun take(): TagRequest? = request.getAndUpdate { null }
}
