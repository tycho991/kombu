package io.github.tycho991.kombu.ui.sync

import io.github.tycho991.kombu.data.recipes.SyncProblem

/** The color of the status light (spec sync-indicator, "Status light"). */
enum class SyncLightState {
    /** The last sync succeeded and nothing is pending. */
    GREEN,

    /** Changes are pending, or the server cannot be reached. */
    YELLOW,

    /** A conflict, a refused change, another failure, or the server rejected the credentials. */
    RED,
}

/**
 * What the status light shows (design D7 of shopping-list-layout): its [state], and whether a sync is [running],
 * which shows turning arrows in the color of the state.
 */
data class SyncLight(
    val state: SyncLightState = SyncLightState.GREEN,
    val running: Boolean = false,
    /** Why the last sync failed, or `null`, for the light's description. */
    val problem: SyncProblem? = null,
    /** Changes not uploaded yet. */
    val pending: Int = 0,
    /** Conflicts and refused changes. */
    val attention: Int = 0,
)

/**
 * The status light for the sync state a list already has (design D7 of shopping-list-layout): red when [attention]
 * (conflicts and refused changes) is above zero or [problem] is anything but [SyncProblem.Offline]; yellow when
 * offline or [pending] is above zero; green otherwise, also before the first sync. Red wins over yellow, and
 * [running] does not change the state: the light keeps the color it had and shows turning arrows.
 */
fun syncLight(running: Boolean, problem: SyncProblem?, pending: Int, attention: Int): SyncLight {
    val state = when {
        attention > 0 || (problem != null && problem != SyncProblem.Offline) -> SyncLightState.RED
        problem == SyncProblem.Offline || pending > 0 -> SyncLightState.YELLOW
        else -> SyncLightState.GREEN
    }
    return SyncLight(state, running, problem, pending, attention)
}
