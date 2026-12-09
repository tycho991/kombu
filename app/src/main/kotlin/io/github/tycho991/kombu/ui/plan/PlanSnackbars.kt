package io.github.tycho991.kombu.ui.plan

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R

/* The notices of the week view, shown one at a time in its snackbar host. */

/** Offers to undo a removal for a few seconds before it is stored (spec "Removing a meal"). */
@Composable
internal fun RemovalSnackbar(state: PlanUiState, actions: PlanActions, snackbars: SnackbarHostState) {
    val removing = state.removing ?: return
    val message = stringResource(
        R.string.plan_removed,
        removing.title.ifBlank { stringResource(R.string.plan_untitled) },
    )
    val undo = stringResource(R.string.plan_undo)
    LaunchedEffect(removing.localId) {
        val result = snackbars.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short)
        actions.onEndRemoval(result == SnackbarResult.ActionPerformed)
    }
}

/** Points out an edit Kombu did not store, with its reason (spec "Refused meal edits are pointed out"). */
@Composable
internal fun RefusalSnackbar(state: PlanUiState, actions: PlanActions, snackbars: SnackbarHostState) {
    val refused = state.refused ?: return
    val message = stringResource(
        when (refused.reason) {
            MealRefusalReason.CONFLICT -> R.string.plan_refused_conflict
            MealRefusalReason.READ_ONLY -> R.string.plan_refused_read_only
            MealRefusalReason.GONE -> R.string.plan_refused_gone
            MealRefusalReason.NOT_FOUND -> R.string.plan_refused_not_found
            MealRefusalReason.RECURRING -> R.string.plan_refused_recurring
            MealRefusalReason.NO_CALENDAR -> R.string.plan_refused_no_calendar
        },
        refused.title,
    )
    LaunchedEffect(refused) {
        snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        actions.onEndRefusal(refused)
    }
}

/** Says that the chosen days hold no planned recipe, and opens no sheet (spec recipe-shopping, "No planned recipe"). */
@Composable
internal fun NoPlannedRecipeSnackbar(state: PlanUiState, actions: PlanActions, snackbars: SnackbarHostState) {
    if (!state.noPlannedRecipe) return
    val message = stringResource(R.string.plan_shopping_none)
    LaunchedEffect(Unit) {
        snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        actions.onEndNoPlannedRecipe()
    }
}
