package io.github.tycho991.kombu.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.tasks.TaskConflict

/** The meal conflict view with its view model (spec "Conflicts on meals"). */
@Composable
fun MealConflictRoute(viewModel: MealConflictViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onClose() }
    MealConflictScreen(state, onBack = onClose, onResolve = viewModel::resolve)
}

/** Both versions of the title, day and slot, servings and recipe, with "Keep mine" and "Take the server's". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealConflictScreen(state: MealConflictUiState, onBack: () -> Unit, onResolve: (Resolution) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.meal_conflict_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.plan_calendars_back))
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading || state.kind == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val intro = when (state.kind) {
                TaskConflict.CHANGED_ON_SERVER_DELETED_HERE -> R.string.meal_conflict_removed_here
                TaskConflict.DELETED_ON_SERVER -> R.string.meal_conflict_removed_server
                else -> R.string.meal_conflict_intro
            }
            Text(stringResource(intro, state.title), style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth()) {
                LabelSpace()
                Heading(stringResource(R.string.meal_conflict_mine))
                Heading(stringResource(R.string.meal_conflict_server))
            }
            HorizontalDivider()
            UnitRow(R.string.meal_conflict_row_title, state.mine?.title, state.server?.title, state)
            UnitRow(
                R.string.meal_conflict_row_when,
                state.mine?.let { whenText(it) },
                state.server?.let { whenText(it) },
                state,
            )
            UnitRow(
                R.string.meal_conflict_row_servings,
                state.mine?.servings?.toString(),
                state.server?.servings?.toString(),
                state,
            )
            UnitRow(R.string.meal_conflict_row_recipe, state.mine?.recipe, state.server?.recipe, state)
            Button(onClick = { onResolve(Resolution.KEEP_MINE) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.meal_conflict_keep))
            }
            OutlinedButton(onClick = { onResolve(Resolution.TAKE_SERVER) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.meal_conflict_take))
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.LabelSpace() {
    Box(Modifier.weight(LABEL_WEIGHT))
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.weight(VALUE_WEIGHT),
    )
}

/** One unit with this device's and the server's value; a removed side says so. */
@Composable
private fun UnitRow(label: Int, mine: String?, server: String?, state: MealConflictUiState) {
    val removed = stringResource(R.string.meal_conflict_removed)
    val nothing = stringResource(R.string.meal_conflict_nothing)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(LABEL_WEIGHT),
        )
        Text(
            if (state.mine == null) removed else mine?.ifBlank { null } ?: nothing,
            modifier = Modifier.weight(VALUE_WEIGHT),
        )
        Text(
            if (state.server == null) removed else server?.ifBlank { null } ?: nothing,
            modifier = Modifier.weight(VALUE_WEIGHT),
        )
    }
}

@Composable
private fun whenText(version: MealVersion): String? {
    val date = version.date ?: return null
    val day = longDate(date)
    val slot = version.slot
    return if (slot == null) {
        stringResource(R.string.meal_conflict_all_day, day)
    } else {
        stringResource(R.string.meal_conflict_when, day, slotName(slot))
    }
}

private const val LABEL_WEIGHT = 0.8f
private const val VALUE_WEIGHT = 1f
