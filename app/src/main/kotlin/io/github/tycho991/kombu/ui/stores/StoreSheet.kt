package io.github.tycho991.kombu.ui.stores

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.LinkedStore
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.stores.KnownStore
import io.github.tycho991.kombu.stores.StoreDetection
import io.github.tycho991.kombu.stores.Visit
import io.github.tycho991.kombu.stores.VisitSource
import io.github.tycho991.kombu.stores.known
import io.github.tycho991.kombu.ui.BusyWhile
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Distances from here on are given in kilometers. */
private const val KILOMETER = 1_000.0

/** Shorter distances are rounded to this many meters. */
private const val METER_STEP = 10

/**
 * The stores of the sheet in their order (spec "The store sheet"): the stores near the last position and the stores
 * linked to [listId], with the chosen store of the visit, linked stores first, then by distance.
 */
internal fun sheetStores(visit: Visit, linked: List<LinkedStore>, listId: Long): List<KnownStore> {
    val nearby = visit.nearby + listOfNotNull(visit.store)
    val ids = nearby.map { it.id }.toSet()
    val ofList = known(linked.filter { it.listId == listId }, emptyList(), null).filter { it.id !in ids }
    val linkedIds = linked.map { it.id }.toSet()
    return (nearby.distinctBy { it.id } + ofList).sortedWith(
        compareBy<KnownStore> { it.id.toString() !in linkedIds }.thenBy { it.distanceMeters ?: Double.MAX_VALUE },
    )
}

/**
 * The store sheet (design D8 of store-detection): the stores near by to choose from, "Not in a store", linking the
 * store of the visit to [list] or removing the link, the failure line and the OpenStreetMap attribution.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // The sheet takes the visit, the links, the list and its callbacks as they are.
internal fun StoreSheet(
    stores: StoreDetection,
    visit: Visit,
    linked: List<LinkedStore>,
    list: LocalTaskList,
    editable: Boolean,
    afterChange: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shown = sheetStores(visit, linked, list.localId)
    BusyWhile()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.store_sheet_title), style = MaterialTheme.typography.titleLarge)
            if (visit.lookupFailed) Hint(stringResource(R.string.store_lookup_failed))
            if (shown.isEmpty()) Hint(stringResource(R.string.store_none_nearby))
            shown.forEach { store ->
                StoreRow(store, store.id == visit.store?.id, linked.isLinked(store, list.localId)) {
                    stores.detector.choose(store)
                    onDismiss()
                }
            }
            Choice(
                stringResource(R.string.store_not_in_store),
                selected = visit.source == VisitSource.NOT_IN_STORE,
                onChoose = {
                    stores.detector.notInStore()
                    onDismiss()
                },
            )
            visit.store?.let { LinkActions(stores, it, linked.isLinked(it, list.localId), list, editable, afterChange) }
            if (shown.isNotEmpty()) Hint(stringResource(R.string.store_attribution))
        }
    }
}

@Composable
private fun StoreRow(store: KnownStore, selected: Boolean, linkedToList: Boolean, onChoose: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val details = listOfNotNull(store.address, store.distanceMeters?.let { distance(it, locale) })
    val separator = stringResource(R.string.list_separator)
    Choice(store.name, selected, details.joinToString(separator).takeIf { it.isNotEmpty() }, onChoose = onChoose) {
        if (linkedToList) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = stringResource(R.string.store_linked_mark))
        }
    }
}

@Composable
private fun Choice(
    title: String,
    selected: Boolean,
    details: String? = null,
    onChoose: () -> Unit,
    end: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onChoose)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            details?.let { Hint(it) }
        }
        end()
    }
}

/** Linking [store] to [list] or removing the link; a read-only list only says whether it is linked. */
@Composable
@Suppress("LongParameterList") // The actions need the store, its link state, the list and the follow-up.
private fun LinkActions(
    stores: StoreDetection,
    store: KnownStore,
    linkedToList: Boolean,
    list: LocalTaskList,
    editable: Boolean,
    afterChange: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val name = list.name.orEmpty()
    when {
        !editable -> Hint(
            stringResource(
                if (linkedToList) R.string.store_linked_read_only else R.string.store_not_linked_read_only,
                name,
            ),
        )

        linkedToList -> OutlinedButton(
            onClick = {
                scope.launch {
                    if (stores.links.unlink(list.localId, store.id.toString()) is EditResult.Done) afterChange()
                }
            },
        ) { Text(stringResource(R.string.store_unlink, name)) }

        else -> OutlinedButton(
            onClick = {
                scope.launch {
                    if (stores.links.link(
                            list.localId,
                            store.mark,
                            store.radiusMeters,
                        ) is EditResult.Done
                    ) {
                        afterChange()
                    }
                }
            },
        ) { Text(stringResource(R.string.store_link, name)) }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** [meters] for the sheet: rounded to ten meters below a kilometer, else in kilometers with one decimal. */
@Composable
private fun distance(meters: Double, locale: Locale): String = if (meters < KILOMETER) {
    stringResource(R.string.store_distance_m, (meters / METER_STEP).roundToInt() * METER_STEP)
} else {
    val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    stringResource(R.string.store_distance_km, format.format(meters / KILOMETER))
}
