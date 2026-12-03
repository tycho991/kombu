package io.github.tycho991.kombu.ui.sync

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

/**
 * Pulling [content] down calls [onSyncNow] (design D9 of shopping-list-layout). The indicator shows while [running],
 * and also from the pull until the sync starts: the scheduler queues the sync first, and an indicator that sprang
 * back in between would look as if the pull had failed. Without a start, as when the sync waits for a network, it
 * hides after a moment. [showIndicator] `false` keeps it hidden, for a screen that already shows the sync.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncPullBox(
    running: Boolean,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
    showIndicator: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    var requested by remember { mutableStateOf(false) }
    LaunchedEffect(requested, running) {
        // Once the sync runs, [running] holds the indicator; until then, it waits a moment.
        if (requested) {
            if (!running) delay(START_WAIT_MILLIS)
            requested = false
        }
    }
    PullToRefreshBox(
        isRefreshing = showIndicator && (running || requested),
        onRefresh = {
            requested = true
            onSyncNow()
        },
        modifier = modifier,
        content = content,
    )
}

/** How long the indicator waits for a queued sync to start. */
private const val START_WAIT_MILLIS = 2_000L
