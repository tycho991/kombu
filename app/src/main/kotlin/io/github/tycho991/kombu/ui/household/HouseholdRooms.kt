package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.data.tasks.ChoreRoom
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.ui.joined
import io.github.tycho991.kombu.ui.shopping.Notice
import java.time.LocalDate
import kotlin.math.roundToInt

/** The notices for a read-only chore list and one gone from the account (spec "Read-only and gone chore lists"). */
@Composable
internal fun HouseholdNotices(state: HouseholdUiState, actions: HouseholdActions) {
    val list = state.list ?: return
    when {
        list.state == TaskListState.GONE -> Notice(
            stringResource(R.string.household_list_gone),
            stringResource(R.string.household_choose_other),
            actions.onChooseList,
        )

        !list.writable -> Notice(stringResource(R.string.household_read_only))
    }
}

/** The area before a chore list is chosen: what it does and the choice (spec "First open"). */
@Composable
internal fun HouseholdIntro(onChooseList: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.household_intro_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.household_intro), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onChooseList) { Text(stringResource(R.string.household_choose_list)) }
    }
}

/**
 * The rooms with their progress and due chores (spec "Rooms with progress"); before the first chore, an offer to start
 * from the catalog (spec "Starting from the catalog").
 */
@Composable
internal fun Rooms(state: HouseholdUiState, onOpenRoom: (String?) -> Unit, onStart: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        if (state.noChores && state.editable) {
            item { CatalogOffer(onStart) }
        }
        items(state.rooms, key = { it.name ?: "" }) { room -> RoomRow(room, onClick = { onOpenRoom(room.name) }) }
    }
}

@Composable
private fun CatalogOffer(onStart: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.household_empty), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onStart) { Text(stringResource(R.string.household_start_catalog)) }
        }
    }
}

@Composable
private fun RoomRow(room: ChoreRoom, onClick: () -> Unit) {
    val percent = (room.progress.progress * PERCENT).roundToInt()
    val due = room.progress.dueCount
    ListItem(
        headlineContent = { Text(room.name ?: stringResource(R.string.household_no_room)) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (due > 0) {
                        pluralStringResource(R.plurals.household_due, due, due)
                    } else {
                        stringResource(R.string.household_nothing_due)
                    },
                )
                LinearProgressIndicator(
                    progress = { room.progress.progress.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        trailingContent = { Text(stringResource(R.string.household_progress, percent)) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * The chores of a room, the most urgent first, then its anytime chores, then its one-off tasks (spec "Rooms with
 * progress", design D9 of fixed-month-and-anytime-chores).
 */
@Composable
internal fun RoomChores(
    state: HouseholdUiState,
    chores: List<Chore>,
    onTick: (Chore) -> Unit,
    onOpen: (Chore) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(chores, key = { it.localId }) { chore ->
            ChoreRow(chore, state, onTick = { onTick(chore) }, onOpen = { onOpen(chore) })
        }
    }
}

@Composable
private fun ChoreRow(chore: Chore, state: HouseholdUiState, onTick: () -> Unit, onOpen: () -> Unit) {
    val urgency = chore.urgency
    val clickable = chore.conflict != null || state.editable
    val details = choreDetails(chore, state.today)
    ListItem(
        headlineContent = { Text(chore.name) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(joined(details))
                if (urgency != null) {
                    LinearProgressIndicator(
                        progress = { urgency.fill.toFloat() },
                        color = levelColor(urgency.level),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        leadingContent = {
            if (state.editable && chore.conflict == null) {
                val label = stringResource(R.string.household_tick, chore.name)
                IconButton(onClick = onTick, modifier = Modifier.semantics { contentDescription = label }) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                }
            } else {
                Row(Modifier.padding(12.dp)) {}
            }
        },
        modifier = if (clickable) Modifier.clickable(onClick = onOpen) else Modifier,
    )
}

/** What the row of [chore] says about it on [today]: conflict, urgency, due date, schedule or when it was last done. */
@Composable
internal fun choreDetails(chore: Chore, today: LocalDate): List<String> = listOfNotNull(
    stringResource(R.string.household_conflict).takeIf { chore.conflict != null },
    stringResource(R.string.chore_anytime).takeIf { chore.anytime },
    chore.urgency?.let { levelText(it.level) },
    chore.due?.takeIf { !chore.anytime }?.let { dueText(it, today) },
    chore.schedule?.takeIf { !chore.anytime }?.let { scheduleText(it) },
    lastDoneText(chore.lastDone, today).takeIf { chore.anytime },
    stringResource(R.string.household_one_off).takeIf { chore.oneOff },
)

/** The bar's color for an urgency level: calm until due, then warm. */
@Composable
private fun levelColor(level: UrgencyLevel): Color = when (level) {
    UrgencyLevel.FINE -> MaterialTheme.colorScheme.primary
    UrgencyLevel.SOON -> MaterialTheme.colorScheme.tertiary
    UrgencyLevel.DUE, UrgencyLevel.OVERDUE -> MaterialTheme.colorScheme.error
}

private const val PERCENT = 100

/** The actions of an open room: renaming it in a list that can be changed, and making its tag. */
@Composable
internal fun RoomActions(onRename: (() -> Unit)?, onTag: (() -> Unit)?) {
    if (onRename != null) {
        IconButton(onClick = onRename) {
            Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.household_rename_room))
        }
    }
    if (onTag != null) {
        IconButton(onClick = onTag) {
            Icon(painterResource(R.drawable.ic_nfc), stringResource(R.string.tag_make))
        }
    }
}
