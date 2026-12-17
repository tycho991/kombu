package io.github.tycho991.kombu.ui.household

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.tasks.Chore
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One part of a chore's line; the part that names the urgency [level] is shown in its color. */
private class LinePart(val text: String, val level: UrgencyLevel? = null)

@Composable
private fun lineParts(chore: Chore, today: LocalDate): List<LinePart> = listOfNotNull(
    LinePart(stringResource(R.string.household_conflict)).takeIf { chore.conflict != null },
    LinePart(stringResource(R.string.chore_anytime)).takeIf { chore.anytime },
    chore.urgency?.let { LinePart(levelText(it.level), it.level) },
    chore.due?.takeIf { !chore.anytime }?.let { LinePart(relativeDueText(it, today)) },
    chore.schedule?.takeIf { !chore.anytime }?.let { LinePart(scheduleText(it)) },
    LinePart(lastDoneText(chore.lastDone, today)).takeIf { chore.anytime },
    LinePart(stringResource(R.string.household_one_off)).takeIf { chore.oneOff },
)

/**
 * What the tile of [chore] says about it on [today]: conflict, urgency, due date relative to today, schedule or when
 * it was last done (spec "Due date relative to today").
 */
@Composable
internal fun choreDetails(chore: Chore, today: LocalDate): List<String> = lineParts(chore, today).map { it.text }

/** The line of [chore]'s tile, its parts joined, with the level word in the level's color (design D6 of room-tiles). */
@Composable
internal fun choreLine(chore: Chore, today: LocalDate): AnnotatedString {
    val parts = lineParts(chore, today)
    val separator = stringResource(R.string.list_separator)
    val levelStyle = chore.urgency?.let { SpanStyle(color = levelColor(it.level), fontWeight = FontWeight.Medium) }
    return buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            if (index > 0) append(separator)
            if (part.level != null && levelStyle != null) {
                withStyle(levelStyle) { append(part.text) }
            } else {
                append(part.text)
            }
        }
    }
}

/** The color of an urgency level's word: calm until due, then warm. */
@Composable
private fun levelColor(level: UrgencyLevel): Color = when (level) {
    UrgencyLevel.FINE -> MaterialTheme.colorScheme.primary
    UrgencyLevel.SOON -> MaterialTheme.colorScheme.tertiary
    UrgencyLevel.DUE, UrgencyLevel.OVERDUE -> MaterialTheme.colorScheme.error
}

/**
 * The due date as days from [today]: "due today", "due tomorrow", "in 3 days" or "4 days ago" (design D6 of
 * room-tiles).
 */
@Composable
internal fun relativeDueText(due: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, due).toInt()
    return when {
        days == 0 -> stringResource(R.string.chore_due_today)
        days == 1 -> stringResource(R.string.chore_due_tomorrow)
        days > 1 -> pluralStringResource(R.plurals.chore_due_in_days, days, days)
        else -> pluralStringResource(R.plurals.chore_due_days_ago, -days, -days)
    }
}
