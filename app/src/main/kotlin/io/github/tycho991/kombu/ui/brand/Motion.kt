package io.github.tycho991.kombu.ui.brand

import android.content.Context
import android.provider.Settings

/**
 * Whether the user has turned off animations in Android's settings ("Remove animations"), which sets the animator
 * duration scale to 0 (spec app-icon, "Reduced motion").
 */
internal fun animationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
