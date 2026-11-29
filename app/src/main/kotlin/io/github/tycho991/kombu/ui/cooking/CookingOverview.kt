package io.github.tycho991.kombu.ui.cooking

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.recipes.RecipeImage
import io.github.tycho991.kombu.ui.recipes.detail.IngredientRow
import io.github.tycho991.kombu.ui.recipes.detail.Servings

private val PagePadding = 16.dp
private val SectionSpacing = 16.dp
private val RowSpacing = 8.dp
private const val IMAGE_ASPECT_RATIO = 21f / 9f
private const val STEP_PREVIEW_LINES = 2
private const val DONE_ALPHA = 0.5f

/**
 * The overview of cooking mode (spec "Overview", "Ticking off ingredients"): servings, the ingredients to tick off,
 * the way back to the last step, and the list of steps.
 */
@Composable
internal fun CookingOverview(state: CookingUiState.Shown, actions: CookingActions, onOpenStep: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (state.image != null) {
            RecipeImage(state.image, state.imageVersion, Modifier.fillMaxWidth().aspectRatio(IMAGE_ASPECT_RATIO))
        }
        Column(
            modifier = Modifier.padding(PagePadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            state.servings?.let { Servings(it, actions.onServings) }
            state.lastStep?.let { step ->
                Button(onClick = { onOpenStep(step) }) { Text(stringResource(R.string.cooking_continue, step)) }
            }
            if (state.ingredients.isNotEmpty()) Ingredients(state, actions.onToggle)
            if (state.steps.isEmpty()) {
                Text(stringResource(R.string.cooking_no_steps), style = MaterialTheme.typography.bodyLarge)
            } else {
                StepList(state, onOpenStep)
            }
        }
    }
}

@Composable
private fun Ingredients(state: CookingUiState.Shown, onToggle: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
        Text(stringResource(R.string.detail_ingredients), style = MaterialTheme.typography.titleLarge)
        state.ingredients.forEachIndexed { index, row ->
            if (row.heading) {
                Text(row.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            } else {
                Ingredient(row, ticked = index in state.ticked, onToggle = { onToggle(index) })
            }
        }
    }
}

@Composable
private fun Ingredient(row: IngredientRow, ticked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(value = ticked, role = Role.Checkbox, onValueChange = {
            onToggle()
        }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RowSpacing),
    ) {
        Checkbox(checked = ticked, onCheckedChange = null)
        val style = MaterialTheme.typography.titleLarge
        Text(
            row.text,
            style = if (ticked) {
                style.copy(
                    textDecoration = TextDecoration.LineThrough,
                    color = style.color.copy(alpha = DONE_ALPHA),
                )
            } else {
                style
            },
        )
    }
}

@Composable
private fun StepList(state: CookingUiState.Shown, onOpenStep: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
        Text(stringResource(R.string.detail_steps), style = MaterialTheme.typography.titleLarge)
        state.steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpenStep(index + 1) },
                horizontalArrangement = Arrangement.spacedBy(RowSpacing),
            ) {
                Text(
                    stringResource(R.string.detail_step_number, index + 1),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    step.text,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = STEP_PREVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
