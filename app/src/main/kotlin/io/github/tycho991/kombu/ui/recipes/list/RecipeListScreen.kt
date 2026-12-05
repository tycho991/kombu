package io.github.tycho991.kombu.ui.recipes.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.recipes.SortOrder
import io.github.tycho991.kombu.ui.ClearFocusWhenKeyboardCloses
import io.github.tycho991.kombu.ui.SuggestionList
import io.github.tycho991.kombu.ui.recipes.RecipeImage
import io.github.tycho991.kombu.ui.sync.SyncPullBox
import io.github.tycho991.kombu.ui.sync.SyncStatusLight
import io.github.tycho991.kombu.ui.sync.SyncStatusSheet
import io.github.tycho991.kombu.ui.sync.message

private val ScreenPadding = 16.dp
private val ItemSpacing = 8.dp
private val ThumbnailSize = 56.dp
private val ThumbnailCorner = 8.dp

/** The callbacks of [RecipeListScreen]. */
data class RecipeListActions(
    val onSearch: (String) -> Unit = {},
    val onCategory: (String?) -> Unit = {},
    val onToggleKeyword: (String) -> Unit = {},
    val onAttentionOnly: (Boolean) -> Unit = {},
    val onClearSearchAndFilters: () -> Unit = {},
    val onSort: (SortOrder) -> Unit = {},
    val onShowAttention: () -> Unit = {},
    val onOpenRecipe: (Long) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onOpenAccount: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
)

/** The recipe list with its [viewModel]; the callbacks lead to other screens. */
@Composable
fun RecipeListRoute(
    viewModel: RecipeListViewModel,
    onOpenRecipe: (Long) -> Unit = {},
    onCreate: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RecipeListScreen(
        state = state,
        search = viewModel.search,
        actions = RecipeListActions(
            onSearch = viewModel::setSearch,
            onCategory = viewModel::setCategory,
            onToggleKeyword = viewModel::toggleKeyword,
            onAttentionOnly = viewModel::setAttentionOnly,
            onClearSearchAndFilters = viewModel::clearSearchAndFilters,
            onSort = viewModel::setSort,
            onShowAttention = viewModel::showAttention,
            onOpenRecipe = onOpenRecipe,
            onCreate = onCreate,
            onOpenAccount = onOpenAccount,
            onSyncNow = onSyncNow,
            onSignInAgain = onSignInAgain,
        ),
    )
}

/**
 * The start screen: every local recipe with search, filters and sort order (spec recipe-browsing, design D8 of
 * recipe-browse-edit), with the status light in the title bar and pulling down to sync (design D8, D9 of
 * shopping-list-layout). The search field sits at the bottom with its suggestions above it, and "New recipe" above
 * both (design D2 of thumb-reach-layout).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(
    state: RecipeListUiState,
    modifier: Modifier = Modifier,
    search: String = state.listState.search,
    actions: RecipeListActions = RecipeListActions(),
) {
    var status by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recipes_title)) },
                actions = {
                    SyncStatusLight(state.sync.light, onClick = { status = true })
                    SortMenu(state.listState.sort, actions.onSort)
                    IconButton(onClick = actions.onOpenAccount) {
                        Icon(
                            painter = painterResource(R.drawable.ic_account_circle),
                            contentDescription = stringResource(R.string.start_account),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            val label = stringResource(R.string.recipes_new)
            ExtendedFloatingActionButton(
                onClick = actions.onCreate,
                // Material 3 1.4 keeps the text out of the button's merged semantics, so screen readers found an
                // unlabelled button (seen on the emulator); the label goes on the button itself.
                modifier = Modifier.semantics { contentDescription = label },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(label) },
            )
        },
        bottomBar = { SearchBar(search, state.suggestions, actions) },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).fillMaxSize()) {
            FilterRow(state, actions)
            SyncPullBox(
                running = state.sync.running,
                onSyncNow = actions.onSyncNow,
                modifier = Modifier.fillMaxSize(),
                // The first download shows its own progress in the middle of the screen.
                showIndicator = state.empty != EmptyList.Downloading,
            ) {
                when {
                    state.loading -> Centered { CircularProgressIndicator() }
                    state.empty != null -> EmptyState(state.empty, actions)
                    else -> RecipeItems(state.items, actions.onOpenRecipe)
                }
            }
        }
    }
    if (status) RecipeSyncSheet(state.sync, actions, onDismiss = { status = false })
}

/** The full sync status with the recipe count and the way to the recipes that need attention (design D8). */
@Composable
private fun RecipeSyncSheet(sync: RecipeSyncState, actions: RecipeListActions, onDismiss: () -> Unit) {
    SyncStatusSheet(
        light = sync.light,
        lastSuccessAt = sync.status.lastSuccessAt,
        onDismiss = onDismiss,
        onSyncNow = actions.onSyncNow,
        onSignInAgain = actions.onSignInAgain,
    ) {
        val counts = sync.status
        Text(
            pluralStringResource(R.plurals.sync_recipe_count, counts.recipeCount, counts.recipeCount),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (counts.conflictCount > 0) {
            Text(
                pluralStringResource(R.plurals.sync_conflicts, counts.conflictCount, counts.conflictCount),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (sync.attentionCount > 0) {
            TextButton(onClick = {
                onDismiss()
                actions.onShowAttention()
            }) {
                Text(pluralStringResource(R.plurals.sync_show_attention, sync.attentionCount, sync.attentionCount))
            }
        }
    }
}

@Composable
private fun SortMenu(current: SortOrder, onSort: (SortOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.recipes_sort))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                SortOrder.NAME to R.string.recipes_sort_name,
                SortOrder.LAST_CHANGE to R.string.recipes_sort_last_change,
            )
                .forEach { (order, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        leadingIcon = { RadioButton(selected = order == current, onClick = null) },
                        onClick = {
                            open = false
                            onSort(order)
                        },
                    )
                }
        }
    }
}

/**
 * The search field above the area bar and the keyboard, with the [suggestions] directly above it while it is focused
 * (spec "Search field at the bottom", "Recipe suggestions"). A tapped suggestion opens its recipe and leaves the field,
 * so the list is gone when the user comes back; the search text stays.
 */
@Composable
private fun SearchBar(text: String, suggestions: List<RecipeSuggestion>, actions: RecipeListActions) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    ClearFocusWhenKeyboardCloses()
    // Only the keyboard's part above the area bar: the screen's padding already holds the bar (design D2).
    Column(Modifier.fillMaxWidth().imePadding()) {
        SuggestionList(
            rows = if (focused) suggestions else emptyList(),
            label = stringResource(R.string.recipes_suggestions),
            key = { it.localId },
            name = { it.name },
            leading = { Icon(painterResource(R.drawable.ic_restaurant), contentDescription = null) },
            onChoose = {
                focus.clearFocus()
                actions.onOpenRecipe(it.localId)
            },
        )
        SearchField(text, actions.onSearch, Modifier.onFocusChanged { focused = it.isFocused })
    }
}

@Composable
private fun SearchField(text: String, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = text,
        onValueChange = onSearch,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.recipes_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onSearch("") }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.recipes_search_clear),
                    )
                }
            }
        },
        modifier = modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = ItemSpacing),
    )
}

@Composable
private fun RecipeItems(items: List<RecipeListItem>, onOpen: (Long) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(items, key = RecipeListItem::localId) { item ->
            ListItem(
                headlineContent = { Text(item.name) },
                supportingContent = item.category?.let { category -> { Text(category) } },
                leadingContent = {
                    RecipeImage(
                        file = item.thumbnail,
                        version = item.thumbnailVersion,
                        modifier = Modifier.size(ThumbnailSize).clip(RoundedCornerShape(ThumbnailCorner)),
                    )
                },
                trailingContent = item.marker?.let { marker -> { Marker(marker) } },
                modifier = Modifier.clickable { onOpen(item.localId) },
            )
        }
    }
}

@Composable
private fun Marker(marker: RecipeMarker) {
    val (icon, label, tint) = when (marker) {
        RecipeMarker.PENDING -> Triple(
            R.drawable.ic_cloud_upload,
            R.string.recipes_marker_pending,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )

        RecipeMarker.CONFLICT -> Triple(
            R.drawable.ic_call_split,
            R.string.recipes_marker_conflict,
            MaterialTheme.colorScheme.error,
        )

        RecipeMarker.ATTENTION -> Triple(
            R.drawable.ic_warning,
            R.string.recipes_marker_attention,
            MaterialTheme.colorScheme.error,
        )
    }
    Icon(painterResource(icon), contentDescription = stringResource(label), tint = tint)
}

@Composable
private fun EmptyState(empty: EmptyList, actions: RecipeListActions) {
    Centered {
        when (empty) {
            EmptyList.Downloading -> {
                CircularProgressIndicator()
                CenteredText(stringResource(R.string.recipes_empty_downloading))
            }

            is EmptyList.FirstSyncFailed -> {
                CenteredText(stringResource(R.string.recipes_empty_failed))
                CenteredText(empty.problem.message(), MaterialTheme.colorScheme.error)
            }

            EmptyList.NoRecipes -> {
                CenteredText(stringResource(R.string.recipes_empty_none))
                OutlinedButton(onClick = actions.onCreate) { Text(stringResource(R.string.recipes_empty_create)) }
            }

            EmptyList.NothingFound -> {
                CenteredText(stringResource(R.string.recipes_empty_nothing_found))
                OutlinedButton(onClick = actions.onClearSearchAndFilters) {
                    Text(stringResource(R.string.recipes_clear_filters))
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        // Scrollable, so that an empty list can still be pulled down to sync (design D9 of shopping-list-layout).
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(ItemSpacing, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun CenteredText(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text = text, color = color, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
}
