package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateToWithDecay
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.ui.theme.swipeColors
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The chores of a room as tiles under their group headings, the most urgent first, then its anytime chores, then its
 * one-off tasks (spec "Rooms with progress" and "Groups in a room", design D1 and D2 of room-tiles). Above them stands
 * the hint about swiping until it was dismissed (design D5 of room-tiles).
 */
@Composable
internal fun RoomChores(
    state: HouseholdUiState,
    chores: List<Chore>,
    onTick: (Chore) -> Unit,
    onOpen: (Chore) -> Unit,
    onDismissHint: () -> Unit = {},
) {
    val groups = roomGroups(chores)
    val swipeable = state.editable && chores.any { it.conflict == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp)) {
        if (state.swipeHint && swipeable) {
            item(key = HINT_KEY) { SwipeHint(onDismissHint) }
        }
        groups.forEach { group ->
            item(key = "$GROUP_KEY${group.kind.name}") { GroupHeading(group) }
            items(group.chores, key = { it.localId }) { chore ->
                ChoreTile(chore, state, onTick = { onTick(chore) }, onOpen = { onOpen(chore) })
            }
        }
    }
}

@Composable
private fun SwipeHint(onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = TILE_MARGIN, vertical = 8.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The swipe goes towards the end edge, which is the left in a right-to-left layout.
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Text(
                stringResource(if (rtl) R.string.room_swipe_hint_rtl else R.string.room_swipe_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.household_ok)) }
        }
    }
}

@Composable
private fun GroupHeading(group: ChoreGroup) {
    val due = group.kind == ChoreGroupKind.DUE
    val title = stringResource(
        when (group.kind) {
            ChoreGroupKind.DUE -> R.string.room_group_due_title
            ChoreGroupKind.UPCOMING -> R.string.room_group_upcoming
            ChoreGroupKind.ANYTIME -> R.string.room_group_anytime
            ChoreGroupKind.ONE_OFF -> R.string.room_group_one_off
        },
    )
    val count = group.chores.size
    val description = if (due) pluralStringResource(R.plurals.room_group_due, count, count) else title
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = TILE_MARGIN + 4.dp, end = TILE_MARGIN, top = 12.dp, bottom = 4.dp)
            .clearAndSetSemantics {
                heading()
                contentDescription = description
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = if (due) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (due) {
            Badge(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) { Text(count.toString()) }
        }
    }
}

/**
 * A chore's tile. One that can be ticked off sits in a box that a swipe towards the end edge ticks it off with (design
 * D3 of room-tiles); a read-only list and a chore in conflict have neither the swipe nor the action.
 */
@Composable
private fun ChoreTile(chore: Chore, state: HouseholdUiState, onTick: () -> Unit, onOpen: () -> Unit) {
    val clickable = chore.conflict != null || state.editable
    val outer = Modifier.padding(horizontal = TILE_MARGIN, vertical = TILE_GAP).clip(TileShape)
    if (!state.editable || chore.conflict != null) {
        TileFace(chore, state.today, onTick = null, onOpen = onOpen.takeIf { clickable }, modifier = outer)
        return
    }
    SwipeBox(onTick = onTick, modifier = outer) {
        TileFace(chore, state.today, onTick = onTick, onOpen = onOpen)
    }
}

/** Where a swiped tile rests: in place, or at the end edge, which ticks it off. */
private enum class SwipeAnchor { REST, DONE }

/**
 * A box whose [content] a swipe towards the end edge moves, revealing the green area (design D3 of room-tiles). Only
 * the position decides where it goes when the finger is lifted: past [SWIPE_THRESHOLD] of the width it runs to the end
 * and [onTick] is called, otherwise it goes back, however fast the swipe was. The label "Release: done" and its haptic
 * go by the same position.
 */
@Composable
private fun SwipeBox(onTick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val swipe = remember { AnchoredDraggableState(SwipeAnchor.REST) }
    val fling = remember(swipe) { PositionalFling(swipe) }
    val tick by rememberUpdatedState(onTick)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The chore stays in the room after a tick, so its tile goes back for its new place.
    LaunchedEffect(fling.release) {
        fling.release?.let { swipe.animateToWithDecay(it.target, it.velocity) }
    }
    LaunchedEffect(swipe.settledValue) {
        if (swipe.settledValue == SwipeAnchor.DONE) {
            tick()
            swipe.snapTo(SwipeAnchor.REST)
        }
    }
    val moved by remember { derivedStateOf { swipe.shift() > 0f } }
    val past by remember { derivedStateOf { swipe.shift() >= swipe.threshold() } }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(past) {
        if (past) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }
    Box(
        modifier
            .onSizeChanged { size ->
                swipe.updateAnchors(
                    DraggableAnchors {
                        SwipeAnchor.REST at 0f
                        SwipeAnchor.DONE at size.width.toFloat()
                    },
                )
            }
            .anchoredDraggable(
                state = swipe,
                reverseDirection = rtl,
                orientation = Orientation.Horizontal,
                flingBehavior = fling,
            ),
    ) {
        if (moved) SwipeReveal(past, Modifier.matchParentSize())
        // `offset` follows the layout direction, so the face moves towards the end edge in both.
        Box(Modifier.offset { IntOffset(swipe.shift().roundToInt(), 0) }) { content() }
    }
}

/** How far the box is swiped towards the end edge, in pixels; nothing before its width is known. */
private fun AnchoredDraggableState<SwipeAnchor>.shift(): Float = offset.takeIf { !it.isNaN() } ?: 0f

/** The shift past which letting go ticks off; never reached before the width is known. */
private fun AnchoredDraggableState<SwipeAnchor>.threshold(): Float =
    anchors.positionOf(SwipeAnchor.DONE).takeIf { !it.isNaN() && it > 0f }?.let { it * SWIPE_THRESHOLD }
        ?: Float.POSITIVE_INFINITY

/** Where a released swipe goes, with the speed it carries there; [id] tells two equal releases apart. */
private data class SwipeRelease(val target: SwipeAnchor, val velocity: Float, val id: Long)

/**
 * Settles a swipe by its position alone, so that a fast flick short of the threshold goes back (design D3). It only
 * notes where the box goes, as [release]; the box then animates there with a targeted animation, which a touch
 * catches at once. The release's speed carries on only towards where the position sends the box.
 */
private class PositionalFling(private val swipe: AnchoredDraggableState<SwipeAnchor>) : FlingBehavior {
    var release by mutableStateOf<SwipeRelease?>(null)
        private set

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val from = swipe.shift()
        val target = if (from >= swipe.threshold()) SwipeAnchor.DONE else SwipeAnchor.REST
        val towards = swipe.anchors.positionOf(target) - from
        val velocity = initialVelocity.takeIf { towards * it > 0f } ?: 0f
        release = SwipeRelease(target, velocity, (release?.id ?: 0L) + 1)
        return 0f
    }
}

/** The green area a swipe reveals: "Done", or "Release: done" past the threshold. */
@Composable
private fun SwipeReveal(past: Boolean, modifier: Modifier = Modifier) {
    val colors = swipeColors()
    Row(
        modifier
            .background(if (past) colors.release else colors.reveal)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.content)
        Text(
            stringResource(if (past) R.string.room_swipe_release else R.string.room_swipe_done),
            color = colors.content,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/**
 * The face of a chore's tile: its name and line on a background filled from the start edge with its urgency, in the
 * color of its level (design D1 of room-tiles). [onTick] adds the accessibility action that ticks it off (design D4).
 */
@Composable
private fun TileFace(
    chore: Chore,
    today: LocalDate,
    onTick: (() -> Unit)?,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val urgency = chore.urgency
    val fill = urgency?.let { fillColor(it.level) } ?: Color.Transparent
    val tickLabel = stringResource(R.string.household_tick, chore.name)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .drawBehind {
                if (urgency != null) {
                    val width = size.width * urgency.fill.toFloat()
                    drawRect(fill, topLeft = Offset(if (rtl) size.width - width else 0f, 0f), Size(width, size.height))
                }
            }
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .semantics(mergeDescendants = true) {
                if (urgency != null) progressBarRangeInfo = ProgressBarRangeInfo(urgency.fill.toFloat(), 0f..1f)
                if (onTick != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(tickLabel) {
                            onTick()
                            true
                        },
                    )
                }
            }
            .heightIn(min = TILE_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(chore.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            choreLine(chore, today),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The color a tile fills with for an urgency level (design D1 of room-tiles). */
@Composable
private fun fillColor(level: UrgencyLevel): Color = when (level) {
    UrgencyLevel.FINE -> MaterialTheme.colorScheme.primaryContainer
    UrgencyLevel.SOON -> MaterialTheme.colorScheme.tertiaryContainer
    UrgencyLevel.DUE, UrgencyLevel.OVERDUE -> MaterialTheme.colorScheme.errorContainer
}

private val TileShape = RoundedCornerShape(16.dp)
private val TILE_MARGIN = 12.dp
private val TILE_GAP = 3.dp
private val TILE_HEIGHT = 64.dp
private const val SWIPE_THRESHOLD = 0.4f
private const val HINT_KEY = "hint"
private const val GROUP_KEY = "group-"
