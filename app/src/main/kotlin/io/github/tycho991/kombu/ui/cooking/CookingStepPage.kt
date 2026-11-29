package io.github.tycho991.kombu.ui.cooking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.durationparser.StepDuration
import io.github.tycho991.kombu.ingredientparser.ScaledText
import io.github.tycho991.kombu.ui.recipes.highlighted

private val PagePadding = 24.dp
private val TextSpacing = 16.dp
private val SegmentRowHeight = 48.dp
private val SegmentHeight = 6.dp
private val SegmentGap = 4.dp
private val SwipeDownDistance = 72.dp

/** One step in large type, scrolling on its own; a swipe down at its top returns to the overview (design D4). */
@Composable
internal fun CookingStepPage(
    number: Int,
    count: Int,
    step: ScaledText,
    durations: List<StepDuration>,
    onStartTimer: (StepDuration) -> Unit,
    onSwipeDown: () -> Unit,
) {
    val threshold = with(LocalDensity.current) { SwipeDownDistance.toPx() }
    val swipeDown = remember(onSwipeDown, threshold) { SwipeDownConnection(threshold, onSwipeDown) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(swipeDown)
            .verticalScroll(rememberScrollState())
            .padding(PagePadding),
        verticalArrangement = Arrangement.spacedBy(TextSpacing),
    ) {
        Text(
            stringResource(R.string.cooking_step_of, number, count),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(highlighted(step), style = MaterialTheme.typography.headlineSmall)
        if (durations.isNotEmpty()) TimerButtons(durations, onStartTimer)
    }
}

/**
 * Collects the downward drag that the step's column does not consume because it is at its top, and reports a swipe
 * down once it passes [threshold] pixels. A fling or a new drag starts counting again.
 */
private class SwipeDownConnection(private val threshold: Float, private val onSwipeDown: () -> Unit) :
    NestedScrollConnection {
    private var pulled = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 0f) {
            pulled += available.y
            if (pulled >= threshold) {
                pulled = Float.NEGATIVE_INFINITY
                onSwipeDown()
            }
        } else if (available.y < 0f || consumed.y != 0f) {
            pulled = 0f
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        pulled = 0f
        return Velocity.Zero
    }
}

/** One segment per step; the current and earlier steps are filled, and a tap opens a step (design D4). */
@Composable
internal fun StepProgress(count: Int, page: Int, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(SegmentRowHeight).padding(horizontal = SegmentGap),
        horizontalArrangement = Arrangement.spacedBy(SegmentGap),
    ) {
        for (number in 1..count) {
            val label = stringResource(R.string.cooking_segment, number)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics {
                        contentDescription = label
                        selected = number == page
                    }.clickable { onStep(number) },
                contentAlignment = Alignment.Center,
            ) {
                val filled = number <= page
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SegmentHeight)
                        .background(
                            color = if (filled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(SegmentHeight),
                        ),
                )
            }
        }
    }
}
