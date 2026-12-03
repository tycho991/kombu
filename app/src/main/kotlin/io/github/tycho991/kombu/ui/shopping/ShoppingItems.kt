package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.ui.brand.KelpMotif
import io.github.tycho991.kombu.ui.joined

/** The open items by group and the "Done" section, or the empty list's text. */
@Composable
internal fun Items(state: ShoppingUiState, actions: ShoppingActions, onOpen: (ShoppingItem) -> Unit) {
    var doneOpen by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val duplicate = state.duplicate
    LaunchedEffect(duplicate) {
        if (duplicate != null) {
            val index = indexOf(state, duplicate)
            if (index >= 0) listState.animateScrollToItem(index)
        }
    }
    if (state.groups.isEmpty() && state.done.isEmpty()) {
        // The full screen, so the motif sits in the middle and pulling down works anywhere below the field (design D9
        // of shopping-list-layout); scrolling, so a short screen with the keyboard open still reaches the text below
        // the motif.
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Only a list that can be changed gets the motif (spec app-icon, "Where the motif moves").
            if (state.editable) KelpMotif(96.dp, Modifier.align(Alignment.CenterHorizontally))
            Text(
                stringResource(if (state.editable) R.string.shopping_empty else R.string.shopping_empty_read_only),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        // No headers: the groups are told apart by the badges of their items (design D5 of shopping-list-layout).
        state.groups.forEach { group ->
            items(group.items, key = { it.localId }) { item ->
                ItemRow(
                    item,
                    categoryLook(item.category, state.groupOrder),
                    state.editable,
                    highlighted = item == duplicate,
                    onToggle = actions.onToggle,
                    onOpen = onOpen,
                )
            }
        }
        doneSection(state, doneOpen, onToggleSection = { doneOpen = !doneOpen }, actions = actions, onOpen = onOpen)
    }
}

/** The "Done" section, expanded at first and collapsible, with the items ticked off in the last 24 hours. */
private fun LazyListScope.doneSection(
    state: ShoppingUiState,
    expanded: Boolean,
    onToggleSection: () -> Unit,
    actions: ShoppingActions,
    onOpen: (ShoppingItem) -> Unit,
) {
    if (state.done.isEmpty()) return
    item(key = "done") {
        ListItem(
            headlineContent = {
                Text(
                    pluralStringResource(R.plurals.shopping_done, state.done.size, state.done.size),
                    style = MaterialTheme.typography.titleSmall,
                )
            },
            trailingContent = {
                Text(stringResource(if (expanded) R.string.shopping_done_hide else R.string.shopping_done_show))
            },
            modifier = Modifier.clickable(onClick = onToggleSection),
        )
    }
    if (expanded) {
        items(state.done, key = { it.localId }) { item ->
            ItemRow(
                item,
                categoryLook(item.category, state.groupOrder),
                state.editable,
                highlighted = false,
                onToggle = actions.onToggle,
                onOpen = onOpen,
            )
        }
    }
}

/** The position of [item] in the lazy list, which holds only the open items before "Done". */
private fun indexOf(state: ShoppingUiState, item: ShoppingItem): Int = state.groups.flatMap { it.items }.indexOf(item)

/**
 * One item (design D4 of shopping-list-layout): its category badge, its name with the markers for conflicts and
 * refused changes below it, its quantity at the end, the conflict icon, and the checkbox. The row is a compact 48 dp,
 * the height of the checkbox's touch target, instead of the 56 dp of a list item, so more of the list fits the screen.
 */
@Composable
private fun ItemRow(
    item: ShoppingItem,
    look: CategoryLook,
    editable: Boolean,
    highlighted: Boolean,
    onToggle: (ShoppingItem) -> Unit,
    onOpen: (ShoppingItem) -> Unit,
) {
    val markers = listOfNotNull(
        stringResource(R.string.shopping_conflict).takeIf { item.conflict != null },
        stringResource(R.string.shopping_not_uploaded).takeIf { item.uploadError == TaskUploadError.READ_ONLY },
    )
    val background = if (highlighted) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .clickable { onOpen(item) }
            .padding(start = 16.dp, end = 4.dp),
    ) {
        CategoryBadge(look, item.category, done = item.completed)
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                item.summary,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (item.completed) TextDecoration.LineThrough else null,
            )
            if (markers.isNotEmpty()) {
                Text(
                    joined(markers),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item.quantity?.let { stored ->
            Text(
                quantityText(stored),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                // A long quantity is cut short rather than squeezing the name; screen readers still hear all of it.
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).widthIn(max = QuantityMaxWidth),
            )
        }
        if (item.conflict != null) {
            Icon(
                painterResource(R.drawable.ic_warning),
                contentDescription = null,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Checkbox(checked = item.completed, onCheckedChange = { onToggle(item) }, enabled = editable)
    }
}

/** The widest a quantity gets at the end of a row, so that the name keeps most of it. */
private val QuantityMaxWidth = 120.dp
