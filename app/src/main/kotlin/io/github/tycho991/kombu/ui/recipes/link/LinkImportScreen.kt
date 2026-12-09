package io.github.tycho991.kombu.ui.recipes.link

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.login.message

private val ContentPadding = 16.dp
private val Spacing = 12.dp
private val ProgressSize = 24.dp

/** The link import with its [viewModel]; [onResult] leads on when it is done, [onCancel] leaves it. */
@Composable
fun LinkImportRoute(viewModel: LinkImportViewModel, onResult: (LinkImportResult) -> Unit, onCancel: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val result = state.result
    LaunchedEffect(result) {
        if (result != null) onResult(result)
    }
    LinkImportScreen(state = state, onImportWithCookbook = viewModel::importWithCookbook, onCancel = onCancel)
}

/** The link import (spec recipe-import "Loading a recipe page", "Page without a readable recipe"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkImportScreen(
    state: LinkImportUiState,
    modifier: Modifier = Modifier,
    onImportWithCookbook: () -> Unit = {},
    onCancel: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.link_import_title)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.link_import_cancel))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(ContentPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing),
        ) {
            val failure = state.failure
            if (failure == null) {
                Progress(stringResource(R.string.link_import_loading, state.host))
            } else {
                Text(stringResource(failure.messageResource()), style = MaterialTheme.typography.bodyLarge)
                CookbookPart(state, onImportWithCookbook)
            }
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.link_import_cancel))
            }
        }
    }
}

/** The offer to import through Cookbook and what came of it (spec recipe-import "Import through Cookbook"). */
@Composable
private fun CookbookPart(state: LinkImportUiState, onImportWithCookbook: () -> Unit) {
    when (val step = state.cookbook) {
        null -> Unit

        CookbookStep.Importing -> Progress(stringResource(R.string.link_import_cookbook_importing))

        CookbookStep.Waiting -> Progress(stringResource(R.string.link_import_cookbook_waiting))

        CookbookStep.Exists -> Notice(stringResource(R.string.link_import_cookbook_exists))

        is CookbookStep.Refused -> {
            Notice(stringResource(R.string.link_import_cookbook_refused))
            step.message?.let { Text(stringResource(R.string.link_import_cookbook_says, it)) }
        }

        is CookbookStep.Failed -> Notice(step.error.message())
    }
    if (state.cookbookOffered) {
        Button(onClick = onImportWithCookbook, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.link_import_with_cookbook))
        }
        Text(
            stringResource(R.string.link_import_with_cookbook_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Progress(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        CircularProgressIndicator(Modifier.size(ProgressSize))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Notice(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
}

@StringRes
private fun LinkFailure.messageResource(): Int = when (this) {
    LinkFailure.NO_RECIPE -> R.string.link_import_no_recipe
    LinkFailure.NOT_LOADED -> R.string.link_import_not_loaded
    LinkFailure.NOT_HTML -> R.string.link_import_not_html
    LinkFailure.TOO_LARGE -> R.string.link_import_too_large
    LinkFailure.OFFLINE -> R.string.link_import_offline
}
