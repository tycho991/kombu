package io.github.tycho991.kombu.ui.stores

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.LinkedStore
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.stores.KnownStore
import io.github.tycho991.kombu.stores.MIN_READ_INTERVAL_MILLIS
import io.github.tycho991.kombu.stores.StoreDetection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the shopping list shows of store detection above the items of [list] (design D8 of store-detection): the
 * one-time hint while detection is off, or the store line while it is on, saying whether the list is [sorted] by the
 * store's learned order (design D5 of store-order). [afterChange] runs after a link changed.
 */
@Composable
fun StoreTop(
    stores: StoreDetection,
    list: LocalTaskList,
    editable: Boolean,
    sorted: Boolean,
    afterChange: () -> Unit,
) {
    val settings by stores.preferences.settings.collectAsStateWithLifecycle(initialValue = null)
    val current = settings ?: return
    // Kept here, so that its question stays when the hint it was started from is gone.
    val turnOn = rememberTurnOnStores(stores.preferences, current)
    when {
        current.enabled -> StoreLine(stores, list, editable, sorted, afterChange)
        !current.hintAnswered -> StoreHint(stores, turnOn)
    }
    AgreeAgain(stores, current)
}

/** The hint that Kombu can detect the store, with "Turn on" and "No thanks"; both answers hide it for good. */
@Composable
private fun StoreHint(stores: StoreDetection, turnOn: () -> Unit) {
    val scope = rememberCoroutineScope()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.store_hint_text), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = { scope.launch { stores.preferences.answerHint() } }) {
                    Text(stringResource(R.string.store_hint_no))
                }
                TextButton(
                    onClick = {
                        scope.launch { stores.preferences.answerHint() }
                        turnOn()
                    },
                ) { Text(stringResource(R.string.store_hint_turn_on)) }
            }
        }
    }
}

/**
 * The store of the visit with its address, whether the list is [sorted] for it, and a mark when it is linked to
 * [list], or "Choose store"; a tap opens the store sheet. While it is shown and the screen is started, it looks for
 * the store once a minute.
 */
@Composable
private fun StoreLine(
    stores: StoreDetection,
    list: LocalTaskList,
    editable: Boolean,
    sorted: Boolean,
    afterChange: () -> Unit,
) {
    val visit by stores.detector.visit.collectAsStateWithLifecycle()
    val linked by remember(stores) { stores.links.linkedStores() }.collectAsStateWithLifecycle(emptyList())
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(stores, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                stores.detector.detect(arrival = false)
                delay(MIN_READ_INTERVAL_MILLIS)
            }
        }
    }
    var sheet by rememberSaveable { mutableStateOf(false) }
    val store = visit.store
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { sheet = true }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_store), contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(
                store?.name ?: stringResource(R.string.store_choose),
                style = MaterialTheme.typography.bodyLarge,
            )
            store?.address?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (store != null && sorted) {
                Text(
                    stringResource(R.string.store_sorted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (store != null && linked.isLinked(store, list.localId)) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = stringResource(R.string.store_linked_mark))
        }
    }
    if (sheet) {
        StoreSheet(stores, visit, linked, list, editable, afterChange, onDismiss = { sheet = false })
    }
}

/** Whether [store] is linked to the list [listId], as the links stand now. */
internal fun List<LinkedStore>.isLinked(store: KnownStore, listId: Long): Boolean =
    any { it.listId == listId && it.id == store.id.toString() }
