package io.github.tycho991.kombu.ui.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/** The share of the motif's diameter that the wordmark's height takes (design D9 of app-icon). */
private const val WORDMARK_SHARE = 3

/** Below this screen height, the large motif shrinks (design D4 risks). */
private const val SMALL_SCREEN_DP = 600

/** The space between the motif and the wordmark. */
private val WordmarkGap = 8.dp

/**
 * The wordmark `kom·bu /ˈkɔm.bu/` (spec app-icon, "Wordmark"; design D9), deep green on light surfaces and light
 * green on dark ones. Screen readers read it as the app name.
 */
@Composable
internal fun Wordmark(height: Dp, modifier: Modifier = Modifier) {
    val tint = wordmarkTint(MaterialTheme.colorScheme.surface)
    Image(
        painter = painterResource(R.drawable.wordmark),
        contentDescription = stringResource(R.string.app_name),
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.height(height),
    )
}

/** The wordmark's colour on [surface]: deep green on light surfaces, light green on dark ones. */
internal fun wordmarkTint(surface: Color): Color =
    Color(if (surface.luminance() < HALF_LUMINANCE) KelpGeometry.LIGHT_GREEN else KelpGeometry.DEEP_GREEN)

/** The moving motif with the wordmark below it, centred (design D4 and D9 of app-icon). */
@Composable
internal fun KelpBrand(diameter: Dp, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(WordmarkGap),
    ) {
        KelpMotif(diameter)
        Wordmark(diameter / WORDMARK_SHARE)
    }
}

/** [large] on screens of at least 600 dp height, [small] below (design D4 of app-icon). */
@Composable
internal fun motifSize(large: Dp, small: Dp): Dp {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return if (height < SMALL_SCREEN_DP.dp) small else large
}

private const val HALF_LUMINANCE = 0.5f
