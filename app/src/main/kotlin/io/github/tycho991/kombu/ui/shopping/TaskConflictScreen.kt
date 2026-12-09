package io.github.tycho991.kombu.ui.shopping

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
import androidx.compose.material3.Card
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.dueDate
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.chores.ChoreSchedule
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskRepository
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.choreSchedule
import io.github.tycho991.kombu.sync.SyncControl
import io.github.tycho991.kombu.ui.household.dueDateText
import io.github.tycho991.kombu.ui.household.effortText
import io.github.tycho991.kombu.ui.household.scheduleText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** The chore fields of one side of a conflict (spec household-chores, "Conflicts on chores"). */
data class ChoreFields(val schedule: ChoreSchedule, val effort: Effort, val due: LocalDate?)

/**
 * One side of a task conflict: the fields the shopping list shows, and for a chore its [chore] fields instead of the
 * quantity and the done state.
 */
data class ItemVersion(
    val name: String,
    val category: String?,
    val done: Boolean,
    val quantity: String? = null,
    val chore: ChoreFields? = null,
)

/** What the item conflict view shows (design D6 of shopping-list). */
sealed interface TaskConflictUiState {
    /** The task is being read. */
    data object Loading : TaskConflictUiState

    /** The conflict is decided or gone; the view closes. */
    data object Resolved : TaskConflictUiState

    /** The conflict of [task]; a side is `null` where it deleted the item. */
    data class Shown(
        val task: LocalTask,
        val kind: TaskConflict,
        val mine: ItemVersion?,
        val server: ItemVersion?,
        /** Whether the server version moved while the user looked at the conflict. */
        val changedMeanwhile: Boolean = false,
    ) : TaskConflictUiState
}

/** Shows both versions of an item in conflict and applies the user's choice. */
class TaskConflictViewModel(
    private val localId: Long,
    private val tasks: TaskRepository,
    private val sync: SyncControl,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val current = MutableStateFlow<TaskConflictUiState>(TaskConflictUiState.Loading)

    /** The state of the view. */
    val state: StateFlow<TaskConflictUiState> = current

    init {
        viewModelScope.launch { current.value = load(changedMeanwhile = false) }
    }

    /** Keeps the user's version or takes the server's; refused when the server moved meanwhile. */
    fun choose(resolution: Resolution) {
        val shown = current.value as? TaskConflictUiState.Shown ?: return
        viewModelScope.launch {
            if (tasks.resolve(shown.task, resolution)) {
                sync.afterLocalChange()
                current.value = TaskConflictUiState.Resolved
            } else {
                current.value = load(changedMeanwhile = true)
            }
        }
    }

    private suspend fun load(changedMeanwhile: Boolean): TaskConflictUiState = withContext(Dispatchers.Default) {
        val task = tasks.task(localId)
        // A task deleted on the server that came back there counts as changed on both sides, as resolving does.
        val kind = task?.conflict?.let {
            if (it == TaskConflict.DELETED_ON_SERVER && task.server != null) TaskConflict.BOTH_CHANGED else it
        }
        if (task == null || task.state != TaskState.CONFLICT || kind == null) {
            TaskConflictUiState.Resolved
        } else {
            val mine = if (kind == TaskConflict.CHANGED_ON_SERVER_DELETED_HERE) null else task.local
            TaskConflictUiState.Shown(task, kind, version(mine), version(task.server), changedMeanwhile)
        }
    }

    private fun version(ics: String?): ItemVersion? = ics?.let { VTodo.parse(it) }?.let {
        val chore = it.choreSchedule()?.let { schedule ->
            ChoreFields(schedule, Effort.parse(it.effort), it.dueDate(zone()))
        }
        ItemVersion(
            it.summary.orEmpty(),
            it.categories.firstOrNull(),
            it.status == TaskStatus.COMPLETED,
            it.quantity,
            chore,
        )
    }
}

/** The item conflict view with its view model. */
@Composable
fun TaskConflictRoute(viewModel: TaskConflictViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == TaskConflictUiState.Resolved) onClose() }
    TaskConflictScreen(state, onChoose = viewModel::choose, onClose = onClose)
}

/** Both versions of the item side by side, with "Keep mine" and "Take the server's". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskConflictScreen(
    state: TaskConflictUiState,
    onChoose: (Resolution) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.item_conflict_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.lists_back))
                    }
                },
            )
        },
    ) { padding ->
        val shown = state as? TaskConflictUiState.Shown
        if (shown == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(shown.kind.explanation()), style = MaterialTheme.typography.bodyLarge)
            if (shown.changedMeanwhile) {
                Text(
                    stringResource(R.string.item_conflict_changed_meanwhile),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                VersionCard(stringResource(R.string.item_conflict_mine), shown.mine, Modifier.weight(1f))
                VersionCard(stringResource(R.string.item_conflict_server), shown.server, Modifier.weight(1f))
            }
            Button(onClick = { onChoose(Resolution.KEEP_MINE) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.item_conflict_keep_mine))
            }
            OutlinedButton(onClick = { onChoose(Resolution.TAKE_SERVER) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.item_conflict_take_server))
            }
        }
    }
}

@Composable
private fun VersionCard(title: String, version: ItemVersion?, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (version == null) {
                Text(stringResource(R.string.item_conflict_deleted))
            } else {
                Text(version.name, style = MaterialTheme.typography.bodyLarge)
                val chore = version.chore
                if (chore == null) {
                    val none = stringResource(R.string.item_conflict_no_quantity)
                    Text(version.quantity?.let { quantityText(it) } ?: none)
                    Text(version.category ?: stringResource(R.string.shopping_no_category))
                    Text(stringResource(if (version.done) R.string.item_conflict_done else R.string.item_conflict_open))
                } else {
                    Text(version.category ?: stringResource(R.string.household_no_room))
                    Text(scheduleText(chore.schedule))
                    Text(effortText(chore.effort))
                    if (chore.schedule != ChoreSchedule.Anytime) {
                        Text(chore.due?.let { dueDateText(it) } ?: stringResource(R.string.chore_no_due))
                    }
                }
            }
        }
    }
}

private fun TaskConflict.explanation(): Int = when (this) {
    TaskConflict.BOTH_CHANGED -> R.string.item_conflict_both
    TaskConflict.DELETED_ON_SERVER -> R.string.item_conflict_deleted_there
    TaskConflict.CHANGED_ON_SERVER_DELETED_HERE -> R.string.item_conflict_deleted_here
}
