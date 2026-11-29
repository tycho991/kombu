package io.github.tycho991.kombu.ui.cooking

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val BarPadding = 8.dp

/** The callbacks of [CookingScreen]. */
data class CookingActions(
    val onClose: () -> Unit = {},
    val onServings: (Int) -> Unit = {},
    val onToggle: (Int) -> Unit = {},
    val onPage: (Int) -> Unit = {},
    /** The user swiped down on the step page with this number to return to the overview. */
    val onReturnToOverview: (Int) -> Unit = {},
)

/** Cooking mode with its [viewModel]; [onClose] leaves it, also when the recipe disappears. */
@Composable
fun CookingRoute(viewModel: CookingViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state is CookingUiState.Gone) {
        if (state is CookingUiState.Gone) onClose()
    }
    CookingScreen(
        state = state,
        initialPage = viewModel.initialPage,
        actions = CookingActions(
            onClose = onClose,
            onServings = viewModel::setServings,
            onToggle = viewModel::toggle,
            onPage = viewModel::setPage,
            onReturnToOverview = viewModel::returnToOverview,
        ),
    )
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
            if (shown == null) CircularProgressIndicator() else CookingPages(shown, initialPage, actions)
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
