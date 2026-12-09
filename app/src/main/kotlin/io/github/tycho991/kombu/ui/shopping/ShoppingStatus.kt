package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.TaskListState

/** The notices for a read-only list and a list gone from the account (design D5). */
@Composable
internal fun Notices(state: ShoppingUiState, actions: ShoppingActions) {
    val list = state.list ?: return
    when {
        list.state == TaskListState.GONE -> Notice(
            stringResource(R.string.shopping_list_gone),
            stringResource(R.string.lists_stop_confirm),
            actions.onStopUsing,
        )

        !list.writable -> Notice(stringResource(R.string.shopping_read_only))
    }
}

/** The empty state before any list is chosen, with "Manage lists". */
@Composable
internal fun NoList(onManageLists: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.shopping_no_list), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onManageLists) { Text(stringResource(R.string.lists_title)) }
    }
}
