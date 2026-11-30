package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskUploadError

/** The open items by group and the "Done" section, or the empty list's text. */
@Composable
internal fun Items(state: ShoppingUiState, actions: ShoppingActions, onOpen: (ShoppingItem) -> Unit) {
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val duplicate = state.duplicate
    LaunchedEffect(duplicate) {
        if (duplicate != null) {
            val index = indexOf(state, duplicate)
            if (index >= 0) listState.animateScrollToItem(index)
        }
    }
    if (state.groups.isEmpty() && state.done.isEmpty()) {
        Text(
            stringResource(if (state.editable) R.string.shopping_empty else R.string.shopping_empty_read_only),
            modifier = Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        state.groups.forEach { group ->
            item(key = "group-${group.category}") { GroupHeader(group.category) }
            items(group.items, key = { it.localId }) { item ->
                ItemRow(
                    item,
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

/** The collapsible "Done" section with the items ticked off in the last 24 hours. */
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
            ItemRow(item, state.editable, highlighted = false, onToggle = actions.onToggle, onOpen = onOpen)
        }
    }
}

/** The position of [item] in the lazy list, counting the group headers. */
private fun indexOf(state: ShoppingUiState, item: ShoppingItem): Int {
    var index = 0
    state.groups.forEach { group ->
        index++
        val position = group.items.indexOf(item)
        if (position >= 0) return index + position
        index += group.items.size
    }
    return -1
}

@Composable
private fun GroupHeader(category: String?) {
    Text(
        category ?: stringResource(R.string.shopping_no_category),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** One item with its checkbox and its markers for conflicts and refused changes. */
@Composable
private fun ItemRow(
    item: ShoppingItem,
    editable: Boolean,
    highlighted: Boolean,
    onToggle: (ShoppingItem) -> Unit,
    onOpen: (ShoppingItem) -> Unit,
) {
    val markers = listOfNotNull(
        stringResource(R.string.shopping_conflict).takeIf { item.conflict != null },
        stringResource(R.string.shopping_not_uploaded).takeIf { item.uploadError == TaskUploadError.READ_ONLY },
    )
    ListItem(
        headlineContent = {
            Text(
                item.summary,
                textDecoration = if (item.completed) TextDecoration.LineThrough else null,
            )
        },
        supportingContent = if (markers.isEmpty()) null else ({ Text(markers.joinToString(" · ")) }),
        leadingContent = {
            Checkbox(checked = item.completed, onCheckedChange = { onToggle(item) }, enabled = editable)
        },
        trailingContent = if (item.conflict != null) {
            { Icon(painterResource(R.drawable.ic_warning), contentDescription = null) }
        } else {
            null
        },
        colors = if (highlighted) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        modifier = Modifier.clickable { onOpen(item) },
    )
}
