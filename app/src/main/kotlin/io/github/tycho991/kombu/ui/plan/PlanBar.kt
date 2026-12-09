package io.github.tycho991.kombu.ui.plan

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.BottomInputBar
import io.github.tycho991.kombu.ui.ComingFunction
import io.github.tycho991.kombu.ui.InputField
import io.github.tycho991.kombu.ui.InputSuggestions
import io.github.tycho991.kombu.ui.TextAction

/**
 * The plan's bottom field once the plan is loaded, only on a plan the user may change and only when a recipe can be
 * planned from it (spec "Recipe field at the bottom of the plan").
 */
@Composable
internal fun PlanBottomBar(
    state: PlanUiState,
    query: String,
    actions: PlanActions,
    onComing: (ComingFunction) -> Unit,
) {
    val onPlanRecipe = actions.onPlanRecipe
    if (!state.loading && state.editable && onPlanRecipe != null) {
        PlanBar(query, state.suggestions, actions, onPlanRecipe, onComing)
    }
}

/**
 * The plan's bottom field for planning a recipe, above the area bar and the keyboard (design D4 of unified-input-bar,
 * spec meal-plan "Recipe field at the bottom of the plan"): the shared bottom bar with the calendar symbol, the clear
 * button and the microphone, whose notice [onComing] shows, and the [suggestions] for the [query] above it. A tapped
 * suggestion leaves the field and goes to [onPlanRecipe], which asks for the day and slot; the field is emptied once
 * the recipe is planned (spec "Planning a suggestion").
 */
@Composable
private fun PlanBar(
    query: String,
    suggestions: List<RecipeChoice>,
    actions: PlanActions,
    onPlanRecipe: (RecipeChoice) -> Unit,
    onComing: (ComingFunction) -> Unit,
) {
    val focus = LocalFocusManager.current
    BottomInputBar(
        text = query,
        onText = actions.onQuery,
        field = InputField(
            hint = stringResource(R.string.plan_add_recipe_hint),
            leading = R.drawable.ic_calendar_month,
            textAction = TextAction(R.drawable.ic_close, stringResource(R.string.plan_clear)) { actions.onQuery("") },
            coming = listOf(ComingFunction.VOICE),
            onSubmit = { focus.clearFocus() },
        ),
        suggestions = InputSuggestions(
            rows = suggestions,
            label = stringResource(R.string.recipes_suggestions),
            key = { it.localId },
            name = { it.name },
            leading = { Icon(painterResource(R.drawable.ic_restaurant), contentDescription = null) },
            onChoose = {
                focus.clearFocus()
                onPlanRecipe(it)
            },
        ),
        onComing = onComing,
    )
}
