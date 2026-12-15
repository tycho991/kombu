package io.github.tycho991.kombu.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The greens behind a chore swiped to tick it off: [reveal] while swiping, [release] past the threshold (design D3 of
 * room-tiles). The theme's own colors are not green enough, so they are fixed; white text passes 4.5:1 on each.
 */
@Immutable
data class SwipeColors(val reveal: Color, val release: Color, val content: Color = Color.White)

private val LightSwipe = SwipeColors(reveal = Color(0xFF2E7D32), release = Color(0xFF1B5E20))
private val DarkSwipe = SwipeColors(reveal = Color(0xFF2A6E2E), release = Color(0xFF17491A))

/** The swipe greens for the current theme, light or dark. */
@Composable
fun swipeColors(): SwipeColors =
    if (MaterialTheme.colorScheme.surface.luminance() < HALF_LUMINANCE) DarkSwipe else LightSwipe

private const val HALF_LUMINANCE = 0.5f
