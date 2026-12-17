package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The test tag of the quantity wheel. */
internal const val QUANTITY_WHEEL_TAG = "quantity_wheel"

/** The test tag of the unit under the center of the wheel. */
internal const val WHEEL_UNIT_TAG = "quantity_wheel_unit"

/** The test tag of the wheel's cell at [position]. */
internal fun wheelCellTag(position: Int): String = "quantity_wheel_cell_$position"

/** The width of one position of the wheel. */
private val CELL = 64.dp

/** How often a move from outside is made at most before the wheel keeps what the user's scrolls left it at. */
private const val MOVE_TRIES = 10

/** The share of the width at each edge over which the numbers fade out. */
private const val FADE = 0.18f

/**
 * The quantity wheel (design D9 of item-details-redesign, spec "Setting a quantity with a wheel", "Feedback of the
 * wheel"): a row of [labels], one per position, that the user swipes sideways and that rests with the chosen
 * [position] at its center, and the [unit] spelled out under it with an arrow. A tap on a number centers it. A tap on
 * the number resting at the center calls [onCenterTap], which opens or closes the unit choice, as [unitOpen] tells; a
 * tap on a number only near the center, as after a mouse scroll, centers it first. A touch while the wheel turns only
 * stops it, as in any list. Each position
 * that the user's swipe or tap brings to the center goes to [onChoose] with a light haptic tick; a change of
 * [position] from outside, such as another unit, moves the wheel without a tick, after a turn that is still running.
 * For screen readers the wheel is one adjustable control named [label], with [description] as its state and a click
 * action named [unitAction]. While [faded], the number at [position] is only a suggestion and is drawn faded (design
 * D6 of smarter-quantities).
 */
@Composable
internal fun QuantityWheel(
    labels: List<String>,
    position: Int,
    unit: String,
    unitOpen: Boolean,
    label: String,
    description: String,
    unitAction: String,
    enabled: Boolean,
    onChoose: (Int) -> Unit,
    onCenterTap: () -> Unit,
    modifier: Modifier = Modifier,
    faded: Boolean = false,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = position)
    val scope = rememberCoroutineScope()
    // Read on every call, so that a turn always uses the current callback and haptics.
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val choose by rememberUpdatedState(onChoose)
    val centerTap by rememberUpdatedState(onCenterTap)
    val centered by remember(state) { derivedStateOf { centeredIndex(state) } }
    val turns = remember { WheelTurns(position, labels.size) }
    FollowTheCenter(state, position, labels.size, turns, { centered }, kept = { choose(it) }) { index ->
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        choose(index)
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(wheelHeight())
            .testTag(QUANTITY_WHEEL_TAG)
            .wheelSemantics(label, description, position, labels.lastIndex, enabled, unitAction, { centerTap() }) {
                choose(it)
            },
    ) {
        val side = ((maxWidth - CELL) / 2).coerceAtLeast(0.dp)
        CenterMark(unit, unitOpen, enabled)
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
            userScrollEnabled = enabled,
            contentPadding = PaddingValues(horizontal = side),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .wholeNumberScrolls(enabled, labels.lastIndex, CELL, { centered }) { target ->
                    scope.launch { state.animateScrollToItem(target) }
                }
                .fadingEdges(),
        ) {
            itemsIndexed(labels) { index, text ->
                WheelCell(
                    text = text,
                    distance = abs(index - centered),
                    enabled = enabled,
                    faded = faded && index == position,
                    tag = wheelCellTag(index),
                    onClick = {
                        // Only a number resting at the center opens the units; one a mouse scroll left near the
                        // center is centered first. A touch during a turn never gets here: the list takes it to stop
                        // the turn. The check for a running scroll is a safety net should that ever change.
                        if (!state.isScrollInProgress && restsAtCenter(state, index)) {
                            centerTap()
                        } else {
                            scope.launch { state.animateScrollToItem(index) }
                        }
                    },
                )
            }
        }
    }
}

/**
 * The position the wheel showed last and its number of positions, and the [target] of a move from outside that is not
 * done yet (design D9 of item-details-redesign).
 */
private class WheelTurns(var last: Int, var count: Int) {
    /**
     * A position set from outside, such as by another unit; until the jump is made with no scroll still running, or
     * [MOVE_TRIES] tries are used up, nothing is chosen.
     */
    var target: Int? = null
}

/**
 * Calls [turned] for each position that comes to the center by the user's hand: a drag, a fling, a tap, a mouse or a
 * keyboard. A [position] set from outside moves the wheel there without a call, also when the list first clamps its
 * scroll to fewer positions; it waits for a scroll that still runs. If a scroll of the user moves the wheel away right
 * after the jump, or the user's scrolls keep it from the jump [MOVE_TRIES] times, the move ends with a call of [kept],
 * without a tick, for what the wheel then shows.
 */
@Composable
private fun FollowTheCenter(
    state: LazyListState,
    position: Int,
    count: Int,
    turns: WheelTurns,
    centered: () -> Int,
    kept: (Int) -> Unit,
    turned: (Int) -> Unit,
) {
    SideEffect {
        if (position != turns.last || count != turns.count) {
            turns.last = position
            turns.count = count
            turns.target = position.takeIf { it != centered() }
        }
    }
    LaunchedEffect(state) {
        // Before the first layout the list only knows its first item, which is not yet the one at the center.
        val laidOut = snapshotFlow { centered().takeIf { state.layoutInfo.visibleItemsInfo.isNotEmpty() } }
        laidOut.filterNotNull().collect { index ->
            if (turns.target == null && index != turns.last) {
                turns.last = index
                turned(index)
            }
        }
    }
    LaunchedEffect(position, count) {
        // Only a move from outside: the user's own choices are where the wheel already is, or still flinging.
        val target = turns.target ?: return@LaunchedEffect
        // The move waits while the user drags or flings, or a tap still turns the wheel, and is made again if it was
        // refused or a scroll still runs right after it.
        var tries = 0
        do {
            snapshotFlow { state.isScrollInProgress }.first { !it }
            val jumped = try {
                state.scrollToItem(target)
                true
            } catch (refused: CancellationException) {
                // A newer move from outside restarts this effect; anything else is a scroll that began just now.
                if (!isActive) throw refused
                false
            }
            withFrameNanos { }
            tries++
            val again = !jumped || state.isScrollInProgress
        } while (again && tries < MOVE_TRIES)
        turns.target = null
        // A scroll by the user that ended right after the jump, such as a screen reader's, stays, and so does one that
        // kept the wheel from the jump each time: what the wheel shows now is chosen, without a tick. Positions that
        // passed the center while the move was pending get no tick; a scroll that still runs ticks again from here.
        val index = centered()
        if (index != turns.last) {
            turns.last = index
            kept(index)
        }
    }
}

/**
 * The wheel as one adjustable control for screen readers: named [label], with [description] as its state, at
 * [position] of the positions up to [last]; moving it calls [choose] and clicking it, named [unitAction], calls
 * [centerTap], unless it is not [enabled].
 */
private fun Modifier.wheelSemantics(
    label: String,
    description: String,
    position: Int,
    last: Int,
    enabled: Boolean,
    unitAction: String,
    centerTap: () -> Unit,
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
        onClick(label = unitAction) {
            centerTap()
            true
        }
    } else {
        disabled()
    }
}

/**
 * Whether the item at [index] rests with its center at the center of the visible row, give or take [CENTER_SLACK]
 * pixels, as after a snap. A number a mouse or keyboard scroll left near the center is not: a tap on it centers it
 * first.
 */
private fun restsAtCenter(state: LazyListState, index: Int): Boolean {
    val info = state.layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return abs(item.offset + item.size / 2 - center) <= CENTER_SLACK
}

/** The pixels by which a number at rest may lie off the center, for rounding. */
private const val CENTER_SLACK = 2

/** The index of the item whose center is closest to the center of the visible row. */
private fun centeredIndex(state: LazyListState): Int {
    val info = state.layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
        ?: state.firstVisibleItemIndex
}

/**
 * The light background and the mark at the center of the wheel, with the [unit] and an arrow at the bottom, pointing
 * up while the unit choice is [open]. A long unit shrinks to the width of the centered cell. The unit is hidden from
 * screen readers: the wheel's state names it where the heading does not, and its click action opens the choice.
 */
@Composable
private fun CenterMark(unit: String, open: Boolean, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val color = if (enabled) colors.primary else colors.onSurface.copy(alpha = DISABLED)
    Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .widthIn(min = CELL + 8.dp)
                .padding(vertical = 6.dp)
                .fillMaxHeight()
                .background(colors.primary.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // No wider than the centered cell, so that a tap on the unit is a tap on that cell: a long name shrinks.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .widthIn(max = CELL - 4.dp)
                    .clearAndSetSemantics {
                        testTag = WHEEL_UNIT_TAG
                        text = AnnotatedString(unit)
                        hideFromAccessibility()
                    },
            ) {
                val style = MaterialTheme.typography.labelMedium
                // The smallest size does not grow with the font size, so that a long name fits a large font too.
                val smallest = with(LocalDensity.current) { MIN_UNIT_TEXT.toSp() }
                BasicText(
                    text = unit,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = style.fontSize),
                    style = style.copy(color = color),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Arrow(up = open, color = color)
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
                .width(2.dp)
                .height(MARK)
                .background(colors.primary, RoundedCornerShape(1.dp)),
        )
    }
}

/** A small filled triangle, pointing [up] or down. */
@Composable
private fun Arrow(up: Boolean, color: Color) {
    Canvas(Modifier.size(ARROW)) {
        val top = size.height * 0.3f
        val bottom = size.height * 0.7f
        val path = Path().apply {
            if (up) {
                moveTo(0f, bottom)
                lineTo(size.width, bottom)
                lineTo(size.width / 2, top)
            } else {
                moveTo(0f, top)
                lineTo(size.width, top)
                lineTo(size.width / 2, bottom)
            }
            close()
        }
        drawPath(path, color)
    }
}

/** One number of the wheel: larger and bold at the center, smaller and dimmer further out, faded as a suggestion. */
@Composable
private fun WheelCell(
    text: String,
    distance: Int,
    enabled: Boolean,
    faded: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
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
        val style = when {
            centered -> typography.titleLarge
            distance == 1 -> typography.bodyLarge
            else -> typography.bodyMedium
        }
        // A long number such as 5000, or a large font, shrinks to fit the cell instead of being cut.
        BasicText(
            text = text,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = MIN_TEXT, maxFontSize = style.fontSize),
            style = style.copy(
                textAlign = TextAlign.Center,
                fontWeight = if (centered) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    !enabled || faded -> colors.onSurface.copy(alpha = DISABLED)
                    centered -> colors.onSurface
                    distance == 1 -> colors.onSurfaceVariant
                    else -> colors.outline
                },
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

/**
 * The height of the wheel: the space for the ticks, the centered number and the unit below it, which grows with the
 * font size so that the number and the unit never overlap.
 */
@Composable
private fun wheelHeight(): Dp {
    val type = MaterialTheme.typography
    val lines = with(LocalDensity.current) { type.titleLarge.lineHeight.toDp() + type.labelMedium.lineHeight.toDp() }
    return TICK_SPACE + lines + UNIT_SPACE
}

/** The space around the unit at the bottom of the center: the gap above it and the padding below it. */
private val UNIT_SPACE: Dp = 18.dp

/** The smallest size the unit shrinks to, whatever the font size. */
private val MIN_UNIT_TEXT = 8.dp

/** The space above the centered number, where the others have their tick; the unit sits below it. */
private val TICK_SPACE: Dp = 22.dp

/** The height of the mark at the top of the center, which ends above the centered number. */
private val MARK: Dp = 14.dp

/** The size of the arrow beside the unit. */
private val ARROW: Dp = 10.dp

/** The smallest size a number of the wheel shrinks to. */
private val MIN_TEXT = 10.sp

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
