package io.github.tycho991.kombu.ui.household

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.FixedMonths
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.ui.joined
import io.github.tycho991.kombu.ui.shopping.RefusalReason
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** The interval as words, such as "every 2 weeks". */
@Composable
internal fun intervalText(interval: ChoreInterval): String = when (interval.unit) {
    IntervalUnit.DAYS -> pluralStringResource(R.plurals.chore_every_days, interval.count, interval.count)
    IntervalUnit.WEEKS -> pluralStringResource(R.plurals.chore_every_weeks, interval.count, interval.count)
    IntervalUnit.MONTHS -> pluralStringResource(R.plurals.chore_every_months, interval.count, interval.count)
}

/** The name of a way to plan a chore in the chore sheet's choice. */
@Composable
internal fun planText(plan: PlanKind): String = stringResource(
    when (plan) {
        PlanKind.EVERY -> R.string.chore_plan_every
        PlanKind.MONTHS -> R.string.chore_plan_months
        PlanKind.ANYTIME -> R.string.chore_plan_anytime
    },
)

/**
 * The chosen months as words in the app language, such as "in April and October" (design D9 of
 * fixed-month-and-anytime-chores).
 */
@Composable
internal fun monthsText(months: FixedMonths): String {
    val locale = LocalConfiguration.current.locales[0]
    val names = months.months.sorted().map { it.getDisplayName(TextStyle.FULL_STANDALONE, locale) }
    val list = if (names.size == 1) {
        names.single()
    } else {
        stringResource(R.string.list_last, joined(names.dropLast(1), R.string.list_separator_comma), names.last())
    }
    return stringResource(R.string.chore_in_months, list)
}

/** How a chore is planned, as words: its interval, its months, or anytime. */
@Composable
internal fun scheduleText(schedule: ChoreSchedule): String = when (schedule) {
    is ChoreSchedule.Every -> intervalText(schedule.interval)
    is ChoreSchedule.InMonths -> monthsText(schedule.months)
    ChoreSchedule.Anytime -> stringResource(R.string.chore_anytime)
}

/** When an anytime chore was last done, relative to [today] where that is shorter, or that it never was. */
@Composable
internal fun lastDoneText(lastDone: LocalDate?, today: LocalDate): String = when (lastDone) {
    null -> stringResource(R.string.chore_never_done)

    today -> stringResource(R.string.chore_last_done_today)

    else -> {
        val locale = LocalConfiguration.current.locales[0]
        stringResource(
            R.string.chore_last_done,
            lastDone.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
        )
    }
}

/** The name of the unit in the chore sheet's choice. */
@Composable
internal fun unitText(unit: IntervalUnit): String = stringResource(
    when (unit) {
        IntervalUnit.DAYS -> R.string.chore_unit_days
        IntervalUnit.WEEKS -> R.string.chore_unit_weeks
        IntervalUnit.MONTHS -> R.string.chore_unit_months
    },
)

/** The name of the effort. */
@Composable
internal fun effortText(effort: Effort): String = stringResource(
    when (effort) {
        Effort.LIGHT -> R.string.chore_effort_light
        Effort.MEDIUM -> R.string.chore_effort_medium
        Effort.HEAVY -> R.string.chore_effort_heavy
    },
)

/** The name of the urgency level, shown first in a tile's line (spec household-chores, "Urgency of a chore"). */
@Composable
internal fun levelText(level: UrgencyLevel): String = stringResource(
    when (level) {
        UrgencyLevel.FINE -> R.string.chore_level_fine
        UrgencyLevel.SOON -> R.string.chore_level_soon
        UrgencyLevel.DUE -> R.string.chore_level_due
        UrgencyLevel.OVERDUE -> R.string.chore_level_overdue
    },
)

/** The due date as a short date, relative to [today] where that is shorter. */
@Composable
internal fun dueText(due: LocalDate, today: LocalDate): String = when (due) {
    today -> stringResource(R.string.chore_due_today)
    today.plusDays(1) -> stringResource(R.string.chore_due_tomorrow)
    else -> dueDateText(due)
}

/** The due date as a medium date in the app's language, such as "due Dec 12, 2026". */
@Composable
internal fun dueDateText(due: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(
        R.string.chore_due_on,
        due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
    )
}

/** The reason of a refused edit, or `null` when it was stored. */
internal fun EditResult.refusal(): RefusalReason? = when (this) {
    is EditResult.Done -> null
    EditResult.InConflict -> RefusalReason.CONFLICT
    EditResult.ReadOnly -> RefusalReason.READ_ONLY
    EditResult.ListGone -> RefusalReason.LIST_GONE
    EditResult.NotFound -> RefusalReason.NOT_FOUND
}
