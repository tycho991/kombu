package io.github.tycho991.kombu.ui.brand

import android.content.Context
import android.provider.Settings

/**
 * Whether the user has turned off animations in Android's settings ("Remove animations"), which sets the animator
 * duration scale to 0 (spec app-icon, "Reduced motion").
 */
internal fun animationsOff(context: Context): Boolean = animatorDurationScale(context) == 0f

/** The animator duration scale of Android's settings: 1 by default, 0 with "Remove animations". */
internal fun animatorDurationScale(context: Context): Float =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
