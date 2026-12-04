package io.github.tycho991.kombu.ui.plan

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlannedMeal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One day of the week: its date, its all-day events, then the three slots with their meals. Tapping a slot adds a
 * meal there when the plan is [editable]; tapping a meal opens it (spec "Week view", "Adding a meal").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayCard(day: PlanDay, editable: Boolean, onAdd: (MealSlot) -> Unit, onOpen: (PlannedMeal) -> Unit) {
    val colors = if (day.today) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    } else {
        CardDefaults.cardColors()
    }
    Card(colors = colors, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            val name = longDate(day.date)
            val heading = if (day.today) stringResource(R.string.plan_day_today, name) else name
            Text(
                heading,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (day.today) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
            )
            if (day.allDay.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    day.allDay.forEach { MealChip(it, onOpen) }
                }
            }
            MealSlot.entries.forEach { slot ->
                SlotRow(day.date, slot, day.slots[slot].orEmpty(), editable, onAdd, onOpen)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotRow(
    date: LocalDate,
    slot: MealSlot,
    meals: List<PlannedMeal>,
    editable: Boolean,
    onAdd: (MealSlot) -> Unit,
    onOpen: (PlannedMeal) -> Unit,
) {
    val name = slotName(slot)
    val description = stringResource(R.string.plan_add_meal, name, longDate(date))
    val tap = if (editable) {
        Modifier.clickable(onClickLabel = description) { onAdd(slot) }.semantics { contentDescription = description }
    } else {
        Modifier
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).then(tap).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(SLOT_LABEL_WIDTH.dp),
        )
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            meals.forEach { MealChip(it, onOpen) }
        }
    }
}

/** A meal: its title and servings, with markers for recurring, conflict and not uploaded (design D9 of meal-plan). */
@Composable
private fun MealChip(meal: PlannedMeal, onOpen: (PlannedMeal) -> Unit) {
    val container = if (meal.conflict != null) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    Surface(onClick = { onOpen(meal) }, shape = MaterialTheme.shapes.small, color = container) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (meal.recurring) Marker(R.drawable.ic_repeat, R.string.plan_marker_recurring)
            if (meal.conflict != null) Marker(R.drawable.ic_warning, R.string.plan_marker_conflict)
            if (meal.pending || meal.uploadError != null) {
                Marker(R.drawable.ic_cloud_upload, R.string.plan_marker_pending)
            }
            Column {
                Text(
                    meal.title.ifBlank { stringResource(R.string.plan_untitled) },
                    style = MaterialTheme.typography.bodyMedium,
                )
                meal.servings?.let {
                    Text(
                        pluralStringResource(R.plurals.plan_servings, it, it),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun Marker(icon: Int, description: Int) {
    Icon(painterResource(icon), stringResource(description), Modifier.size(MARKER_SIZE.dp))
}

/** The name of [slot] in the app's language. */
@Composable
internal fun slotName(slot: MealSlot): String = stringResource(
    when (slot) {
        MealSlot.BREAKFAST -> R.string.plan_slot_breakfast
        MealSlot.LUNCH -> R.string.plan_slot_lunch
        MealSlot.DINNER -> R.string.plan_slot_dinner
    },
)

/** [date] with weekday, day and month in the locale's order, such as "Friday, December 4" (R5). */
@Composable
internal fun longDate(date: LocalDate): String = formatted(date, "EEEEdMMMM", LocalConfiguration.current.locales[0])

/** [date] with day and short month in the locale's order, such as "Dec 4". */
@Composable
internal fun shortDate(date: LocalDate): String = formatted(date, "dMMM", LocalConfiguration.current.locales[0])

private fun formatted(date: LocalDate, skeleton: String, locale: Locale): String =
    date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))

private const val SLOT_LABEL_WIDTH = 104
private const val MARKER_SIZE = 16
