package io.github.tycho991.kombu.ui.cooking

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.durationparser.StepDuration
import io.github.tycho991.kombu.timers.CookingTimer
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private val BarPadding = 8.dp
private val ButtonSpacing = 8.dp
private const val MILLIS_PER_SECOND = 1_000L

/** One button per duration found in the step's text; a range starts its lower bound (spec "Timers from step text"). */
@Composable
internal fun TimerButtons(durations: List<StepDuration>, onStart: (StepDuration) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(ButtonSpacing)) {
        durations.forEach { duration ->
            val label = stringResource(R.string.cooking_timer_start, duration.text)
            FilledTonalButton(
                onClick = { onStart(duration) },
                modifier = Modifier.semantics { contentDescription = label },
            ) {
                Icon(painterResource(R.drawable.ic_timer), contentDescription = null)
                Text(duration.text, modifier = Modifier.padding(start = ButtonSpacing))
            }
        }
    }
}

/**
 * The running, paused and ringing timers with their remaining time and actions, on every page of cooking mode
 * (spec "Running timers"). [recipeName] tells which timers belong to another recipe.
 */
@Composable
internal fun TimerBar(
    timers: List<CookingTimer>,
    now: Long,
    recipeName: String,
    hints: TimerHints,
    actions: CookingActions,
) {
    if (timers.isEmpty()) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(modifier = Modifier.fillMaxWidth().padding(BarPadding)) {
            if (!hints.canNotify) Hint(stringResource(R.string.timer_hint_no_notifications))
            if (!hints.exactAlarms) Hint(stringResource(R.string.timer_hint_inexact))
            timers.forEach { TimerRow(it, now, recipeName, actions) }
        }
    }
}

/** Why timers may not ring as expected: no notifications, or no exact alarms (design D5). */
internal data class TimerHints(val canNotify: Boolean, val exactAlarms: Boolean)

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
}

@Composable
private fun TimerRow(timer: CookingTimer, now: Long, recipeName: String, actions: CookingActions) {
    val ended = timer.ended(now)
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ButtonSpacing),
        ) {
            Text(
                if (ended) {
                    stringResource(R.string.timer_time_up)
                } else {
                    DateUtils.formatElapsedTime(timer.remaining(now) / MILLIS_PER_SECOND)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (timer.recipeName == recipeName) {
                    stringResource(R.string.timer_running_text, timer.step, timer.label)
                } else {
                    stringResource(R.string.timer_other_recipe_text, timer.recipeName, timer.step, timer.label)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(ButtonSpacing)) {
            when {
                ended -> TextButton(onClick = { actions.onCancelTimer(timer.id) }) {
                    Text(stringResource(R.string.timer_dismiss))
                }

                timer.paused -> TextButton(onClick = { actions.onResumeTimer(timer.id) }) {
                    Text(stringResource(R.string.timer_resume))
                }

                else -> TextButton(onClick = { actions.onPauseTimer(timer.id) }) {
                    Text(stringResource(R.string.timer_pause))
                }
            }
            TextButton(onClick = { actions.onExtendTimer(timer.id, 1.minutes) }) {
                Text(stringResource(R.string.timer_extend, 1))
            }
            val rest = timer.extensionMillis
            if (ended && rest != null) {
                val minutes = rest.milliseconds.inWholeMinutes.toInt().coerceAtLeast(1)
                TextButton(onClick = { actions.onExtendTimer(timer.id, rest.milliseconds) }) {
                    Text(stringResource(R.string.timer_extend, minutes))
                }
            }
            if (!ended) {
                TextButton(
                    onClick = { actions.onCancelTimer(timer.id) },
                ) { Text(stringResource(R.string.timer_cancel)) }
            }
        }
    }
}
