package io.github.tycho991.kombu.ui.household

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.UrgencyLevel
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.ui.theme.swipeColors
import java.time.LocalDate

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
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { distance -> distance * SWIPE_THRESHOLD })
    val track = remember(swipe) { SwipeTrack(swipe) }
    track.rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tick by rememberUpdatedState(onTick)
    // Only a swipe let go past the threshold ticks off: a fast flick settles at the end by its speed alone, so the
    // box goes back without a tick. The chore stays in the room, so its tile goes back for its new place too (design
    // D3 of room-tiles).
    LaunchedEffect(swipe.settledValue) {
        if (swipe.settledValue == SwipeToDismissBoxValue.StartToEnd) {
            if (track.takeRelease()) {
                tick()
                swipe.snapTo(SwipeToDismissBoxValue.Settled)
            } else {
                swipe.reset()
            }
        }
    }
    val past = track.past
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(past) {
        if (past) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }
    SwipeToDismissBox(
        state = swipe,
        backgroundContent = {
            if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) SwipeReveal(past)
        },
        modifier = outer
            .onSizeChanged { track.width = it.width }
            .pointerInput(track) { awaitEachGesture { with(track) { follow() } } },
        enableDismissFromEndToStart = false,
    ) {
        TileFace(chore, state.today, onTick = onTick, onOpen = onOpen)
    }
}

/**
 * How far the finger has swiped a tile towards its end edge, as a share of the tile's width, and whether it was let go
 * past the threshold (design D3 of room-tiles). The travel counts after the touch slop, as the swipe itself does, so
 * the label "Release: done", its haptic and the tick go by the same number as the box. Label and haptic show only while
 * a finger is down, so a flick that runs on after the finger is up shows neither.
 */
private class SwipeTrack(private val swipe: SwipeToDismissBoxState) {
    /** The tile's width in pixels. */
    var width = 0

    /** Whether the layout runs from right to left, where the end edge is on the left. */
    var rtl = false
    private var share by mutableFloatStateOf(0f)
    private var pressed by mutableStateOf(false)

    /** A release past the threshold whose settle at the end has not ticked off yet. */
    private var pending = false

    /** Whether a finger holds the tile past the threshold now. */
    val past: Boolean get() = pressed && share >= SWIPE_THRESHOLD

    /** Whether the box settled at the end after a release past the threshold; asking takes the answer. */
    fun takeRelease(): Boolean = pending.also { pending = false }

    /** Follows one gesture before the swipe handles it, to see how far the finger went when it is lifted. */
    suspend fun AwaitPointerEventScope.follow() {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // A box at rest has no release waiting; one still on its way to the end keeps the one it carries.
        val atRest = swipe.settledValue == SwipeToDismissBoxValue.Settled &&
            swipe.currentValue == SwipeToDismissBoxValue.Settled &&
            swipe.targetValue == SwipeToDismissBoxValue.Settled
        if (atRest) pending = false
        pressed = true
        share = 0f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.firstOrNull { it.id == down.id }?.let { change ->
                share = travel(change.position.x - down.position.x, viewConfiguration.touchSlop)
            }
        } while (event.changes.any { it.pressed })
        if (share >= SWIPE_THRESHOLD) pending = true
        pressed = false
    }

    private fun travel(dx: Float, slop: Float): Float {
        val along = if (rtl) -dx else dx
        return if (width > 0) (along - slop).coerceAtLeast(0f) / width else 0f
    }
}

/** The green area a swipe reveals: "Done", or "Release: done" past the threshold. */
@Composable
private fun SwipeReveal(past: Boolean) {
    val colors = swipeColors()
    Row(
        Modifier
            .fillMaxSize()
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
