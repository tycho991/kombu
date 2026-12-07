package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The test tag of the quantity wheel. */
internal const val QUANTITY_WHEEL_TAG = "quantity_wheel"

/** The test tag of the wheel's cell at [position]. */
internal fun wheelCellTag(position: Int): String = "quantity_wheel_cell_$position"

/** The width of one position of the wheel. */
private val CELL = 56.dp

/** The height of the wheel. */
private val HEIGHT = 76.dp

/** The share of the width at each edge over which the numbers fade out. */
private const val FADE = 0.18f

/**
 * The quantity wheel (design D9 of item-details-redesign, spec "Setting a quantity with a wheel", "Feedback of the
 * wheel"): a row of [labels], one per position, that the user swipes sideways and that rests with the chosen
 * [position] at its center. A tap on a number centers it. Each position that the user's swipe or tap brings to the
 * center goes to [onChoose] with a light haptic tick; a change of [position] from outside, such as another unit,
 * moves the wheel without a tick. For screen readers the wheel is one adjustable control named [label], with
 * [description] as its state.
 */
@Composable
internal fun QuantityWheel(
    labels: List<String>,
    position: Int,
    label: String,
    description: String,
    enabled: Boolean,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = position)
    val scope = rememberCoroutineScope()
    val choose by rememberUpdatedState(onChoose)
    val centered by remember(state) { derivedStateOf { centeredIndex(state) } }
    FollowTheCenter(state, position, labels.size, { centered }, choose)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(HEIGHT)
            .testTag(QUANTITY_WHEEL_TAG)
            .wheelSemantics(label, description, position, labels.lastIndex, enabled, choose),
    ) {
        val side = ((maxWidth - CELL) / 2).coerceAtLeast(0.dp)
        CenterMark()
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
            userScrollEnabled = enabled,
            contentPadding = PaddingValues(horizontal = side),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .fadingEdges(),
        ) {
            itemsIndexed(labels) { index, text ->
                WheelCell(
                    text = text,
                    distance = abs(index - centered),
                    enabled = enabled,
                    tag = wheelCellTag(index),
                    onClick = { scope.launch { state.animateScrollToItem(index) } },
                )
            }
        }
    }
}

/**
 * Chooses each position that a swipe or tap brings to the center, with a light tick, and moves the wheel to a
 * [position] set from outside, without one (design D9 of item-details-redesign).
 */
@Composable
private fun FollowTheCenter(
    state: LazyListState,
    position: Int,
    count: Int,
    centered: () -> Int,
    choose: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    // The position last chosen or set from outside, so that a quick turn back is never missed.
    val last = remember { intArrayOf(position) }
    SideEffect { last[0] = position }
    LaunchedEffect(state) {
        snapshotFlow(centered).collect { index ->
            if (index != last[0]) {
                last[0] = index
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                choose(index)
            }
        }
    }
    LaunchedEffect(position, count) {
        if (position != centered() && !state.isScrollInProgress) state.scrollToItem(position)
    }
}

/**
 * The wheel as one adjustable control for screen readers: named [label], with [description] as its state, at
 * [position] of the positions up to [last]; moving it calls [choose] unless it is not [enabled].
 */
private fun Modifier.wheelSemantics(
    label: String,
    description: String,
    position: Int,
    last: Int,
    enabled: Boolean,
    choose: (Int) -> Unit,
): Modifier = semantics {
    contentDescription = label
    stateDescription = description
    progressBarRangeInfo = ProgressBarRangeInfo(
        current = position.toFloat(),
        range = 0f..last.toFloat(),
        steps = (last - 1).coerceAtLeast(0),
    )
    if (enabled) {
        setProgress { value ->
            val target = value.roundToInt().coerceIn(0, last)
            if (target != position) choose(target)
            true
        }
    } else {
        disabled()
    }
}

/** The index of the item whose center is closest to the center of the visible row. */
private fun centeredIndex(state: LazyListState): Int {
    val info = state.layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
        ?: state.firstVisibleItemIndex
}

/** The light background and the mark at the center of the wheel. */
@Composable
private fun CenterMark() {
    Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .width(CELL + 8.dp)
                .padding(vertical = 6.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), RoundedCornerShape(16.dp)),
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
                .width(2.dp)
                .height(26.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
        )
    }
}

/** One number of the wheel: larger and bold at the center, smaller and dimmer further out. */
@Composable
private fun WheelCell(text: String, distance: Int, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val centered = distance == 0
    Column(
        Modifier
            .width(CELL)
            .fillMaxHeight()
            .clickable(enabled = enabled, onClick = onClick)
            // The wheel is one control for screen readers; the cells only keep a tag for tests.
            .clearAndSetSemantics { testTag = tag },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        if (centered) {
            Spacer(Modifier.height(TICK_SPACE))
        } else {
            Spacer(Modifier.height(4.dp))
            Box(Modifier.width(2.dp).height(14.dp).background(colors.outlineVariant, RoundedCornerShape(1.dp)))
            Spacer(Modifier.height(8.dp))
        }
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            style = when {
                centered -> typography.titleLarge
                distance == 1 -> typography.bodyLarge
                else -> typography.bodyMedium
            },
            fontWeight = if (centered) FontWeight.Bold else FontWeight.Normal,
            color = when {
                !enabled -> colors.onSurface.copy(alpha = DISABLED)
                centered -> colors.onSurface
                distance == 1 -> colors.onSurfaceVariant
                else -> colors.outline
            },
        )
    }
}

/** The space above the centered number, where the others have their tick. */
private val TICK_SPACE: Dp = 32.dp

/** The alpha of disabled content in Material 3. */
private const val DISABLED = 0.38f

/** Fades the content out towards both edges. */
private fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                FADE to Color.Black,
                1f - FADE to Color.Black,
                1f to Color.Transparent,
                startX = 0f,
                endX = size.width,
            ),
            topLeft = Offset.Zero,
            size = size,
            blendMode = BlendMode.DstIn,
        )
    }
