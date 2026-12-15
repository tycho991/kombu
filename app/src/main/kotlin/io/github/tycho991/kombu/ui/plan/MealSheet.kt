package io.github.tycho991.kombu.ui.plan

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.meals.MealSlot
import io.github.tycho991.kombu.data.meals.PlannedMeal
import io.github.tycho991.kombu.data.meals.SyncedPeriod
import io.github.tycho991.kombu.ui.BusyWhile
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * The one sheet for adding and editing a meal (design D9 of meal-plan): a search over the local recipes with free
 * text when nothing is picked, a servings stepper, day and slot pickers, and for an existing meal "Open recipe" and
 * "Remove". A recurring meal or a read-only plan shows the meal without offering a change.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
@Suppress("LongParameterList") // The sheet takes its target, the recipes and one callback per action.
internal fun MealSheet(
    target: SheetTarget,
    recipes: List<RecipeChoice>,
    today: LocalDate,
    editable: Boolean,
    onDismiss: () -> Unit,
    onAdd: (MealDraft) -> Unit = {},
    onSave: (PlannedMeal, MealDraft) -> Unit = { _, _ -> },
    onRemove: (PlannedMeal) -> Unit = {},
    onOpenRecipe: (Long) -> Unit = {},
) {
    val meal = (target as? SheetTarget.Edit)?.details?.meal
    val changeable = editable && meal?.recurring != true
    var title by rememberSaveable { mutableStateOf(meal?.title.orEmpty()) }
    var recipeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var servings by rememberSaveable { mutableStateOf(meal?.servings) }
    var date by rememberSaveable(stateSaver = DateSaver) {
        mutableStateOf(meal?.date ?: (target as SheetTarget.Add).date)
    }
    // An all-day event has no slot until the user picks one, so that changing its servings keeps it all-day.
    var slot by rememberSaveable { mutableStateOf(meal?.slot ?: (target as? SheetTarget.Add)?.slot) }
    val picked = recipes.firstOrNull { it.localId == recipeId }
    // Fully expanded: half expanded, the buttons at the end would sit below the screen edge.
    BusyWhile()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(
                    R.string.meal_sheet_title,
                    slot?.let { slotName(it) } ?: stringResource(R.string.plan_all_day),
                    longDate(date),
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            if (target is SheetTarget.Edit) {
                MealHeader(target, changeable, editable, title, onTitle = { title = it }, onOpenRecipe)
            } else {
                RecipeSearch(
                    title = title,
                    picked = picked,
                    recipes = recipes,
                    onTitle = { title = it },
                    onPick = { choice ->
                        recipeId = choice?.localId
                        if (choice != null) {
                            title = choice.name
                            servings = choice.servings
                        }
                    },
                )
            }
            Servings(servings, changeable) { servings = it }
            if (changeable) {
                DayPicker(date, today) { date = it }
                SlotPicker(slot) { slot = it }
                SheetButtons(
                    meal = meal,
                    draft = MealDraft(title, picked, servings, date, slot),
                    enabled = title.isNotBlank() || meal?.hasRecipe == true,
                    onAdd = onAdd,
                    onSave = onSave,
                    onRemove = onRemove,
                )
            }
            Spacer(Modifier.padding(bottom = 8.dp))
        }
    }
}

/**
 * The title of an existing meal, editable only for a changeable meal without recipe, with "Open recipe" for a recipe
 * meal and the note why a recurring meal or a read-only plan offers no change.
 */
@Composable
private fun MealHeader(
    target: SheetTarget.Edit,
    changeable: Boolean,
    editable: Boolean,
    title: String,
    onTitle: (String) -> Unit,
    onOpenRecipe: (Long) -> Unit,
) {
    val meal = target.details.meal
    if (meal.hasRecipe || !changeable) {
        Text(meal.title, style = MaterialTheme.typography.titleMedium)
    } else {
        OutlinedTextField(
            value = title,
            onValueChange = onTitle,
            label = { Text(stringResource(R.string.meal_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (meal.hasRecipe) RecipeLink(target, onOpenRecipe)
    when {
        meal.recurring -> Text(stringResource(R.string.meal_recurring_note))
        !editable -> Text(stringResource(R.string.meal_read_only_note))
    }
}

/** "Remove" for an existing meal, and "Plan" or "Save". */
@Composable
@Suppress("LongParameterList") // The buttons take the meal, the draft and one callback per button.
private fun SheetButtons(
    meal: PlannedMeal?,
    draft: MealDraft,
    enabled: Boolean,
    onAdd: (MealDraft) -> Unit,
    onSave: (PlannedMeal, MealDraft) -> Unit,
    onRemove: (PlannedMeal) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (meal != null) TextButton(onClick = { onRemove(meal) }) { Text(stringResource(R.string.meal_remove)) }
        Spacer(Modifier.weight(1f))
        Button(onClick = { if (meal == null) onAdd(draft) else onSave(meal, draft) }, enabled = enabled) {
            Text(stringResource(if (meal == null) R.string.meal_add else R.string.meal_save))
        }
    }
}

/** Whether the meal is planned for a recipe, uploaded or still waiting for the recipe's Cookbook id. */
private val PlannedMeal.hasRecipe: Boolean get() = recipeId != null || pendingRecipeLocalId != null

/** The search field over the local recipes; the typed text is the title of a meal without recipe. */
@Composable
private fun RecipeSearch(
    title: String,
    picked: RecipeChoice?,
    recipes: List<RecipeChoice>,
    onTitle: (String) -> Unit,
    onPick: (RecipeChoice?) -> Unit,
) {
    if (picked != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.meal_recipe, picked.name),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onPick(null) }) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.meal_clear_recipe))
            }
        }
        return
    }
    OutlinedTextField(
        value = title,
        onValueChange = onTitle,
        label = { Text(stringResource(R.string.meal_search_label)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val query = title.trim()
    if (query.isNotEmpty()) {
        recipes.filter { it.name.contains(query, ignoreCase = true) }.take(MAX_MATCHES).forEach { choice ->
            ListItem(
                headlineContent = { Text(choice.name) },
                leadingContent = { Icon(painterResource(R.drawable.ic_restaurant), contentDescription = null) },
                modifier = Modifier.clickable { onPick(choice) },
            )
        }
    }
}

/** "Open recipe" for a meal whose recipe is on the device, or the note that it is not (spec "Recipe deleted"). */
@Composable
private fun RecipeLink(target: SheetTarget.Edit, onOpenRecipe: (Long) -> Unit) {
    val recipe = target.details.recipeLocalId
    if (recipe != null) {
        OutlinedButton(onClick = { onOpenRecipe(recipe) }) { Text(stringResource(R.string.meal_open_recipe)) }
    } else {
        Text(stringResource(R.string.meal_recipe_missing), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The servings stepper; below 1 the meal has no servings. */
@Composable
private fun Servings(servings: Int?, changeable: Boolean, onChange: (Int?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.meal_servings_label), modifier = Modifier.weight(1f))
        if (changeable) {
            IconButton(
                onClick = { onChange(servings?.let { it - 1 }?.takeIf { it > 0 }) },
                enabled = servings != null,
            ) {
                Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.meal_servings_fewer))
            }
        }
        Text(
            servings?.toString() ?: stringResource(R.string.meal_servings_none),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (changeable) {
            IconButton(onClick = { onChange((servings ?: 0) + 1) }, enabled = (servings ?: 0) < MAX_SERVINGS) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.meal_servings_more))
            }
        }
    }
}

/** The day, stepped by one within the synced period. */
@Composable
private fun DayPicker(date: LocalDate, today: LocalDate, onChange: (LocalDate) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.meal_day_label), modifier = Modifier.weight(1f))
        val earlier = date.minusDays(1)
        val later = date.plusDays(1)
        IconButton(onClick = { onChange(earlier) }, enabled = SyncedPeriod.contains(today, earlier)) {
            Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.meal_day_earlier))
        }
        Text(
            date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale)),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        IconButton(onClick = { onChange(later) }, enabled = SyncedPeriod.contains(today, later)) {
            Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.meal_day_later))
        }
    }
}

/** The three slots to choose from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotPicker(slot: MealSlot?, onChange: (MealSlot) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.meal_slot_label))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MealSlot.entries.forEach { option ->
                FilterChip(
                    selected = option == slot,
                    onClick = { onChange(option) },
                    label = { Text(slotName(option)) },
                )
            }
        }
    }
}

private val DateSaver = androidx.compose.runtime.saveable.Saver<LocalDate, Long>(
    save = { it.toEpochDay() },
    restore = { LocalDate.ofEpochDay(it) },
)

private const val MAX_MATCHES = 5
private const val MAX_SERVINGS = 99
