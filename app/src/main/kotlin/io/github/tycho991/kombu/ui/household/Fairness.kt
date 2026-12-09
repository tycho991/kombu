package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.FairShare
import io.github.tycho991.kombu.chores.Fairness
import io.github.tycho991.kombu.data.tasks.ChoreListRepository
import io.github.tycho991.kombu.data.tasks.ChoreRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How the chores of the last 28 days were shared, or `null` while it loads. */
data class FairnessUiState(val shares: List<FairShare>? = null)

/** The fairness view's numbers from the completions of the chore list (spec household-chores, "Fairness view"). */
@OptIn(ExperimentalCoroutinesApi::class)
class FairnessViewModel(
    choreLists: ChoreListRepository,
    chores: ChoreRepository,
    private val clock: () -> Long,
    private val zone: () -> ZoneId,
) : ViewModel() {
    /** The day the 28 days end on; [refreshDay] moves it on after midnight. */
    private val day = MutableStateFlow(today())

    /** The state of the view. */
    val state: StateFlow<FairnessUiState> = choreLists.list()
        .flatMapLatest { list -> list?.let { chores.completions(it.localId) } ?: flowOf(emptyList()) }
        .combine(day) { completions, today -> FairnessUiState(Fairness.of(completions, today, zone())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), FairnessUiState())

    /** Counts the 28 days up to the current day, as after the view comes back past midnight. */
    fun refreshDay() {
        day.value = today()
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** The fairness view with its view model. */
@Composable
fun FairnessRoute(viewModel: FairnessViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshDay()
        onPauseOrDispose {}
    }
    FairnessScreen(state, onBack)
}

/**
 * Each person's completions of the last 28 days and their share of the effort, light counting 1, medium 2 and heavy
 * 3; completions from other apps together at the end (design D8 of household-chores).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FairnessScreen(state: FairnessUiState, onBack: () -> Unit) {
    val percent = NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).apply {
        maximumFractionDigits = 1
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.fairness_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.household_back))
                    }
                },
            )
        },
    ) { padding ->
        val shares = state.shares ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    stringResource(if (shares.isEmpty()) R.string.fairness_none else R.string.fairness_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(shares, key = { it.login ?: "" }) { share ->
                ListItem(
                    headlineContent = {
                        Text(share.name ?: share.login ?: stringResource(R.string.fairness_other_apps))
                    },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(pluralStringResource(R.plurals.fairness_completions, share.count, share.count))
                            LinearProgressIndicator(
                                progress = { share.share.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    trailingContent = { Text(percent.format(share.share)) },
                )
            }
        }
    }
}
