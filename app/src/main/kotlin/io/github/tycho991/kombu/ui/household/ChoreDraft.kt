package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.chores.CatalogChore
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.tasks.Chore

/** What the chore sheet starts with. */
internal data class ChoreDraft(
    val name: String,
    val room: String,
    val count: Int,
    val unit: IntervalUnit,
    val effort: Effort,
) {
    companion object {
        /** A new chore named [name], with the values of the catalog chore [from] or a weekly chore in [room]. */
        fun new(name: String, from: CatalogChore?, room: String?): ChoreDraft = ChoreDraft(
            name = from?.name ?: name,
            room = from?.room ?: room.orEmpty(),
            count = from?.interval?.count ?: 1,
            unit = from?.interval?.unit ?: IntervalUnit.WEEKS,
            effort = from?.effort ?: Effort.MEDIUM,
        )

        /** The values of [chore]; a one-off task starts as a weekly chore. */
        fun of(chore: Chore): ChoreDraft = ChoreDraft(
            name = chore.name,
            room = chore.room.orEmpty(),
            count = chore.interval?.count ?: 1,
            unit = chore.interval?.unit ?: IntervalUnit.WEEKS,
            effort = chore.effort,
        )
    }
}
