package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.atomic.AtomicInteger

/**
 * How many sheets and dialogs are open (design D6 of store-detection). An arrival in a linked store opens its list
 * only while none is, so that no unsaved input is lost.
 */
class BusyScreens {
    private val open = AtomicInteger()

    /** Whether a sheet or dialog is open. */
    val busy: Boolean get() = open.get() > 0

    internal fun enter() {
        open.incrementAndGet()
    }

    internal fun leave() {
        open.decrementAndGet()
    }
}

/** The app's [BusyScreens]; a screen shown alone gets one of its own. */
internal val LocalBusyScreens = staticCompositionLocalOf { BusyScreens() }

/** Counts the calling sheet or dialog as open while it is shown and [active] (design D6 of store-detection). */
@Composable
internal fun BusyWhile(active: Boolean = true) {
    val screens = LocalBusyScreens.current
    DisposableEffect(screens, active) {
        if (active) screens.enter()
        onDispose { if (active) screens.leave() }
    }
}
