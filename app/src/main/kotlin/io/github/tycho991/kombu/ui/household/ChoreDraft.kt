package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.chores.CatalogChore
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.FixedMonths
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.tasks.Chore
import java.io.Serializable
import java.time.Month

/** How the chore sheet plans a chore (design D8 of fixed-month-and-anytime-chores). */
internal enum class PlanKind {
    /** Every [ChoreDraft.count] [ChoreDraft.unit]s. */
    EVERY,

    /** In the chosen [ChoreDraft.months]. */
    MONTHS,

    /** Whenever needed. */
    ANYTIME,
}

/** What the chore sheet starts with. */
internal data class ChoreDraft(
    val name: String,
    val room: String,
    val count: Int,
    val unit: IntervalUnit,
    val effort: Effort,
    val plan: PlanKind = PlanKind.EVERY,
    val months: Set<Month> = emptySet(),
) {
    /** The choice of how the chore is planned that the sheet starts with. */
    val choice: PlanChoice get() = PlanChoice(plan, count.toString(), unit, months)

    /** Whether the sheet's fields still hold this draft, with no due date picked ([dueDay] `null`). */
    fun isShownBy(name: String, room: String, choice: PlanChoice, effort: Effort, dueDay: Long?): Boolean =
        name == this.name && room == this.room && choice == this.choice && effort == this.effort && dueDay == null

    companion object {
        /** A new chore named [name], with the values of the catalog chore [from] or a weekly chore in [room]. */
        fun new(name: String, from: CatalogChore?, room: String?): ChoreDraft = ChoreDraft(
            name = from?.name ?: name,
            room = from?.room ?: room.orEmpty(),
            count = from?.interval?.count ?: 1,
            unit = from?.interval?.unit ?: IntervalUnit.WEEKS,
            effort = from?.effort ?: Effort.MEDIUM,
        )

        /**
         * The values of [chore]; a one-off task starts as a weekly chore, and a chore on fixed months offers the
         * interval of its months when switched to an interval.
         */
        fun of(chore: Chore): ChoreDraft {
            val schedule = chore.schedule
            val interval = when (schedule) {
                is ChoreSchedule.Every -> schedule.interval
                is ChoreSchedule.InMonths -> schedule.months.fallback()
                else -> ChoreInterval(1, IntervalUnit.WEEKS)
            }
            return ChoreDraft(
                name = chore.name,
                room = chore.room.orEmpty(),
                count = interval.count,
                unit = interval.unit,
                effort = chore.effort,
                plan = when (schedule) {
                    is ChoreSchedule.InMonths -> PlanKind.MONTHS
                    ChoreSchedule.Anytime -> PlanKind.ANYTIME
                    else -> PlanKind.EVERY
                },
                months = (schedule as? ChoreSchedule.InMonths)?.months?.months.orEmpty(),
            )
        }
    }
}

/**
 * How the chore sheet plans a chore right now: the [plan] and the fields of each kind, kept while another kind is
 * chosen. It is [Serializable], so the sheet keeps it across a configuration change.
 */
internal data class PlanChoice(
    val plan: PlanKind,
    /** The count of the interval as typed. */
    val count: String,
    val unit: IntervalUnit,
    val months: Set<Month>,
) : Serializable {
    /** The schedule of the choice, or `null` while it gives none: a count out of range, or no month chosen. */
    val schedule: ChoreSchedule?
        get() = when (plan) {
            PlanKind.EVERY -> count.toIntOrNull()?.takeIf { it in 1..ChoreInterval.MAX_COUNT }?.let {
                ChoreSchedule.Every(ChoreInterval(it, unit))
            }

            PlanKind.MONTHS -> months.takeIf { it.isNotEmpty() }?.let { ChoreSchedule.InMonths(FixedMonths(it)) }

            PlanKind.ANYTIME -> ChoreSchedule.Anytime
        }

    private companion object {
        private const val serialVersionUID = 1L
    }
}
