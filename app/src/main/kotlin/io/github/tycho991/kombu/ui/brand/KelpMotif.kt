package io.github.tycho991.kombu.ui.brand

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The test tag of [KelpMotif]; the motif has no other semantics. */
internal const val KELP_MOTIF_TAG = "kelp_motif"

/** The share of the circle's height that the motif leaves free above it for the rising bubbles (design D3). */
private const val BUBBLE_SPACE = 0.45f

private val DeepGreen = Color(KelpGeometry.DEEP_GREEN)
private val LightGreen = Color(KelpGeometry.LIGHT_GREEN)
private val MidGreen = Color(KelpGeometry.MID_GREEN)

/** The paths of the motif, parsed once. */
private class KelpPaths {
    val large: Path = parse(KelpGeometry.LARGE_FROND)
    val small: Path = parse(KelpGeometry.SMALL_FROND)
    val backWave: Path = parse(KelpGeometry.BACK_WAVE)
    val frontWave: Path = parse(KelpGeometry.FRONT_WAVE)
    val circle: Path = Path().apply {
        val radius = KelpGeometry.VISIBLE_SIZE / 2
        val centre = KelpGeometry.VISIBLE_START + radius
        addOval(Rect(Offset(centre, centre), radius))
    }

    private fun parse(data: String): Path = PathParser().parsePathString(data).toPath()
}

/**
 * The kelp motif in a slow, seamless loop (spec app-icon, "Motif in motion"; design D3): a circle of [diameter] in
 * the icon's green with the swaying fronds and the moving waves, and above it room for the bubbles that rise out of
 * it. It moves only while it is on screen. Screen readers skip it. With animations turned off it stands still, without
 * bubbles, and it reads that setting again whenever the screen comes back (design D5). [frameObserver] sees the time
 * of every frame; tests use it.
 */
@Composable
internal fun KelpMotif(diameter: Dp, modifier: Modifier = Modifier, frameObserver: ((Long) -> Unit)? = null) {
    val context = LocalContext.current
    var still by remember(context) { mutableStateOf(animationsOff(context)) }
    LifecycleResumeEffect(context) {
        still = animationsOff(context)
        onPauseOrDispose { }
    }
    var visible by remember { mutableStateOf(false) }
    val observer by rememberUpdatedState(frameObserver)
    val paths = remember { KelpPaths() }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(still, visible) {
        if (still || !visible) return@LaunchedEffect
        // Continue where the motion stopped when the motif comes back on screen.
        val start = withInfiniteAnimationFrameMillis { it } - time
        while (true) {
            withInfiniteAnimationFrameMillis { now ->
                time = now - start
                observer?.invoke(time)
            }
        }
    }
    // Bubbles outside the circle take the colour that shows on the surface around it.
    val outside = if (MaterialTheme.colorScheme.surface.luminance() < HALF) LightGreen else DeepGreen
    Canvas(
        modifier
            .size(width = diameter, height = diameter * (1 + BUBBLE_SPACE))
            .onGloballyPositioned { visible = it.boundsInWindow().run { width > 0 && height > 0 } }
            .clearAndSetSemantics { testTag = KELP_MOTIF_TAG },
    ) {
        val frame = if (still) stillFrame() else kelpFrame(time)
        val unit = size.width / KelpGeometry.VISIBLE_SIZE
        translate(top = size.width * BUBBLE_SPACE) {
            scale(unit, pivot = Offset.Zero) {
                translate(-KelpGeometry.VISIBLE_START, -KelpGeometry.VISIBLE_START) {
                    drawMotif(paths, frame, outside)
                }
            }
        }
    }
}

private const val HALF = 0.5f

/** Draws [frame] on the 108 grid: the circle with fronds and waves, then the bubbles inside and outside it. */
private fun DrawScope.drawMotif(paths: KelpPaths, frame: KelpFrame, outside: Color) {
    clipPath(paths.circle) {
        drawRect(DeepGreen, topLeft = Offset.Zero, size = Size(KelpGeometry.GRID, KelpGeometry.GRID))
        drawPath(paths.large.moved(frame.large, KelpGeometry.LARGE_BASE_X, KelpGeometry.LARGE_BASE_Y), LightGreen)
        drawPath(paths.small.moved(frame.small, KelpGeometry.SMALL_BASE_X, KelpGeometry.SMALL_BASE_Y), MidGreen)
        translate(frame.backWave.dx, frame.backWave.dy) {
            drawPath(paths.backWave, MidGreen, alpha = KelpGeometry.BACK_WAVE_ALPHA)
        }
        translate(frame.frontWave.dx, frame.frontWave.dy) {
            drawPath(paths.frontWave, MidGreen, alpha = KelpGeometry.FRONT_WAVE_ALPHA)
        }
        frame.bubbles.forEach { drawCircle(LightGreen, it.radius, Offset(it.x, it.y), alpha = it.alpha) }
    }
    clipPath(paths.circle, clipOp = ClipOp.Difference) {
        frame.bubbles.forEach { drawCircle(outside, it.radius, Offset(it.x, it.y), alpha = it.alpha) }
    }
}

/** A copy of the path moved by the [pose] about the pivot ([pivotX], [pivotY]). */
private fun Path.moved(pose: FrondPose, pivotX: Float, pivotY: Float): Path {
    val affine = pose.affine(pivotX, pivotY)
    val matrix = Matrix().apply {
        values[Matrix.ScaleX] = affine[0]
        values[Matrix.SkewY] = affine[1]
        values[Matrix.SkewX] = affine[2]
        values[Matrix.ScaleY] = affine[3]
        values[Matrix.TranslateX] = affine[4]
        values[Matrix.TranslateY] = affine[5]
    }
    return Path().apply {
        addPath(this@moved)
        transform(matrix)
    }
}
