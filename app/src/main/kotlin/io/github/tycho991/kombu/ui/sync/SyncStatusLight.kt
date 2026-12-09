package io.github.tycho991.kombu.ui.sync

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.brand.animationsOff

private val Green = Color(0xFF2E7D32)
private val Yellow = Color(0xFFF9A825)
private val OnYellow = Color(0xFF1D1B20)

/** One turn of the arrows while a sync runs. */
private const val TURN_MILLIS = 1_000

/**
 * The status light in a title bar (design D7 of shopping-list-layout, spec sync-indicator): a colored circle with a
 * sign, so the states differ without color vision, and turning arrows while a sync runs. Tapping it calls [onClick],
 * which opens the [SyncStatusSheet].
 */
@Composable
fun SyncStatusLight(light: SyncLight, onClick: () -> Unit) {
    val description = stringResource(R.string.sync_light_description, light.summary())
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        LightDot(light, size = 22)
    }
}

/** The light's circle with its sign, at [size] dp; also the heading of the sheet. */
@Composable
internal fun LightDot(light: SyncLight, size: Int) {
    val (background, content) = when (light.state) {
        SyncLightState.GREEN -> Green to Color.White
        SyncLightState.YELLOW -> Yellow to OnYellow
        SyncLightState.RED -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
    }
    val sign = when {
        light.running -> R.drawable.ic_sync
        light.state == SyncLightState.GREEN -> R.drawable.ic_check
        light.state == SyncLightState.YELLOW -> R.drawable.ic_arrow_upward
        else -> R.drawable.ic_priority_high
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size.dp).background(background, CircleShape),
    ) {
        val signModifier = Modifier.size((size * SIGN_SHARE).dp)
        Icon(
            painterResource(sign),
            contentDescription = null,
            tint = content,
            modifier = if (light.running) signModifier.rotate(turningAngle()) else signModifier,
        )
    }
}

/** The angle of the sign while a sync runs: turning, or still when the user removed animations. */
@Composable
private fun turningAngle(): Float {
    if (animationsOff(LocalContext.current)) return 0f
    val angle by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing), RepeatMode.Restart),
    )
    return angle
}

/** The sign's size relative to the circle: 14 dp in 22 dp. */
private const val SIGN_SHARE = 14f / 22f

private const val FULL_TURN = 360f
