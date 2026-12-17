package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.data.tasks.Chore

/** The kinds of groups a room shows its chores in, in their order (design D2 of room-tiles). */
enum class ChoreGroupKind {
    /** Chores of the levels due and overdue. */
    DUE,

    /** Chores of the levels fine and soon. */
    UPCOMING,

    /** Anytime chores. */
    ANYTIME,

    /** One-off tasks. */
    ONE_OFF,
}

/** One group of a room: its [kind] and its [chores], never empty. */
data class ChoreGroup(val kind: ChoreGroupKind, val chores: List<Chore>)

/**
 * Splits the [chores] of a room, already in the order of the spec "Rooms with progress", into their groups, keeping
 * their order and leaving out empty groups (spec "Groups in a room"). A regular chore without an urgency, which the
 * data does not produce today, goes to the end of [ChoreGroupKind.UPCOMING], so that no chore is ever hidden.
 */
fun roomGroups(chores: List<Chore>): List<ChoreGroup> {
    val byKind = chores.groupBy { it.groupKind() }
    val upcoming = byKind[ChoreGroupKind.UPCOMING].orEmpty().sortedBy { it.urgency == null }
    return ChoreGroupKind.entries.mapNotNull { kind ->
        val members = if (kind == ChoreGroupKind.UPCOMING) upcoming else byKind[kind].orEmpty()
        members.takeIf { it.isNotEmpty() }?.let { ChoreGroup(kind, it) }
    }
}

private fun Chore.groupKind(): ChoreGroupKind = when {
    oneOff -> ChoreGroupKind.ONE_OFF
    anytime -> ChoreGroupKind.ANYTIME
    urgency?.isDue == true -> ChoreGroupKind.DUE
    else -> ChoreGroupKind.UPCOMING
}
