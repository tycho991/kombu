package io.github.tycho991.kombu.ui.navigation

import android.content.Intent
import io.github.tycho991.kombu.timers.AndroidTimerSystem

/** A timer notification's way into cooking mode: the recipe [localId] at [step] (from 1), design D6 of cooking-mode. */
data class CookingLink(val localId: Long, val step: Int)

/** The cooking link this intent carries, or `null` for an ordinary start of the app. */
fun Intent.cookingLink(): CookingLink? {
    val localId = getLongExtra(AndroidTimerSystem.EXTRA_LOCAL_ID, NONE)
    val step = getIntExtra(AndroidTimerSystem.EXTRA_STEP, NONE.toInt())
    return if (localId > 0 && step > 0) CookingLink(localId, step) else null
}

private const val NONE = -1L
