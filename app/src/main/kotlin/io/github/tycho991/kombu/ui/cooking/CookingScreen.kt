package io.github.tycho991.kombu.ui.cooking

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.durationparser.StepDuration
import io.github.tycho991.kombu.timers.CookingTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

private val BarPadding = 8.dp
private const val TICK_MILLIS = 1_000L

/** The callbacks of [CookingScreen]. */
data class CookingActions(
    val onClose: () -> Unit = {},
    val onServings: (Int) -> Unit = {},
    val onToggle: (Int) -> Unit = {},
    val onPage: (Int) -> Unit = {},
    /** The user swiped down on the step page with this number to return to the overview. */
    val onReturnToOverview: (Int) -> Unit = {},
    /** Starts a timer for a duration of the step with this number. */
    val onStartTimer: (Int, StepDuration) -> Unit = { _, _ -> },
    val onPauseTimer: (String) -> Unit = {},
    val onResumeTimer: (String) -> Unit = {},
    val onExtendTimer: (String, Duration) -> Unit = { _, _ -> },
    /** Stops a timer; for an ended timer this dismisses it. */
    val onCancelTimer: (String) -> Unit = {},
)

/**
 * Cooking mode with its [viewModel]; [onClose] leaves it, also when the recipe disappears. The first timer of a session
 * asks for the notification permission where Android has one; without it, [alarm] rings for ended timers while
 * cooking mode is shown (spec "Notification permission for timers", design D5).
 */
@Composable
fun CookingRoute(viewModel: CookingViewModel, onClose: () -> Unit, alarm: InAppAlarm = rememberRingtoneAlarm()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timers by viewModel.running.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(viewModel.now()) }
    var canNotify by remember { mutableStateOf(viewModel.canNotify) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = viewModel.canNotify
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = viewModel.now()
            delay(TICK_MILLIS)
        }
    }
    // The user may change the permission in the system settings while cooking mode is in the background.
    LifecycleResumeEffect(Unit) {
        canNotify = viewModel.canNotify
        onPauseOrDispose {}
    }
    LaunchedEffect(state is CookingUiState.Gone) {
        if (state is CookingUiState.Gone) onClose()
    }
    val ringHere = !canNotify && timers.any { it.ended(now) }
    DisposableEffect(ringHere) {
        if (ringHere) alarm.start()
        onDispose { alarm.stop() }
    }
    CookingScreen(
        state = state,
        initialPage = viewModel.initialPage,
        timers = timers,
        now = now,
        canNotify = canNotify,
        exactAlarms = viewModel.exactAlarms,
        actions = CookingActions(
            onClose = onClose,
            onServings = viewModel::setServings,
            onToggle = viewModel::toggle,
            onPage = viewModel::setPage,
            onReturnToOverview = viewModel::returnToOverview,
            onStartTimer = { step, duration ->
                if (!canNotify && !asked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    asked = true
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.startTimer(step, duration)
            },
            onPauseTimer = viewModel::pauseTimer,
            onResumeTimer = viewModel::resumeTimer,
            onExtendTimer = viewModel::extendTimer,
            onCancelTimer = viewModel::cancelTimer,
        ),
    )
}

@Composable
private fun rememberRingtoneAlarm(): InAppAlarm {
    val context = LocalContext.current
    return remember(context) { RingtoneAlarm(context) }
}

/**
 * Cooking mode (spec cooking-mode, design D4): the overview on page 0 and one page per step, a segmented progress
 * bar, previous and next buttons, and the screen kept on for as long as it is shown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookingScreen(
    state: CookingUiState,
    modifier: Modifier = Modifier,
    initialPage: Int = 0,
    timers: List<CookingTimer> = emptyList(),
    now: Long = 0,
    canNotify: Boolean = true,
    exactAlarms: Boolean = true,
    actions: CookingActions = CookingActions(),
) {
    val shown = state as? CookingUiState.Shown
    Scaffold(
        // Waiting at the stove must not turn the screen off (spec "Screen stays on").
        modifier = modifier.fillMaxSize().keepScreenOn(),
        topBar = {
            TopAppBar(
                title = { Text(shown?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = actions.onClose) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cooking_close))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
            if (shown == null) {
                CircularProgressIndicator()
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) { CookingPages(shown, initialPage, actions) }
                    TimerBar(timers, now, shown.name, TimerHints(canNotify, exactAlarms), actions)
                }
            }
        }
    }
}

@Composable
private fun CookingPages(state: CookingUiState.Shown, initialPage: Int, actions: CookingActions) {
    val stepCount = state.steps.size
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, stepCount)) { stepCount + 1 }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { actions.onPage(pager.currentPage) }
    Column(modifier = Modifier.fillMaxSize()) {
        if (stepCount > 0) {
            StepProgress(stepCount, pager.currentPage, onStep = { scope.show(pager, it) })
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            if (page == 0) {
                CookingOverview(state, actions, onOpenStep = { scope.show(pager, it) })
            } else {
                CookingStepPage(
                    number = page,
                    count = stepCount,
                    step = state.steps[page - 1],
                    durations = state.durations.getOrElse(page - 1) { emptyList() },
                    onStartTimer = { actions.onStartTimer(page, it) },
                    onSwipeDown = {
                        actions.onReturnToOverview(page)
                        scope.show(pager, 0)
                    },
                )
            }
        }
        if (stepCount > 0) PageButtons(pager, stepCount, onShow = { scope.show(pager, it) })
    }
}

@Composable
private fun PageButtons(pager: PagerState, stepCount: Int, onShow: (Int) -> Unit) {
    val page = pager.currentPage
    Row(
        modifier = Modifier.fillMaxWidth().padding(BarPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = { onShow(page - 1) }, enabled = page > 0) {
            Text(stringResource(R.string.cooking_previous))
        }
        TextButton(onClick = { onShow(page + 1) }, enabled = page < stepCount) {
            Text(stringResource(if (page == 0) R.string.cooking_start else R.string.cooking_next))
        }
    }
}

private fun CoroutineScope.show(pager: PagerState, page: Int) {
    launch { pager.animateScrollToPage(page) }
}
