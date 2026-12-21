package io.github.tycho991.kombu.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.stores.Arrival
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.showArea
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Looks for the store each time Kombu comes to the foreground, and opens the list of a linked store on arrival
 * (design D6 of store-detection): only on the root of an area with no sheet or dialog open, with a message.
 */
@Composable
internal fun StoreArrivals(
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
    snackbars: SnackbarHostState,
) {
    val detector = dependencies.stores?.detector ?: return
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    // Listens before the first detection starts, so that the arrival on start is not missed.
    LaunchedEffect(detector) {
        detector.arrivals.collect { arrival ->
            val quiet = { backStack.size == 1 && backStack.lastOrNull().isAreaRoot() && !dependencies.busy.busy }
            val opened = if (quiet()) open(arrival, dependencies, backStack, scope, quiet) else null
            opened?.let {
                scope.launch {
                    snackbars.showSnackbar(
                        resources.getString(R.string.store_arrival, it, arrival.store.name),
                    )
                }
            }
        }
    }
    // Runs only while the activity is started: nothing reads the position in the background.
    LifecycleStartEffect(detector) {
        val detection = scope.launch { detector.detect(arrival = true) }
        onStopOrDispose { detection.cancel() }
    }
}

private fun NavKey?.isAreaRoot(): Boolean =
    this == Route.RecipeList || this is Route.Plan || this == Route.ShoppingList || this is Route.Household

/**
 * Opens the list for [arrival] (spec "Which list opens"): the open list when it is linked to the store, else the one
 * linked last. Returns the list's name, or `null` when none of the lists is known on this device or the screen is no
 * longer [quiet] after reading them: the user may have opened something meanwhile.
 */
private suspend fun open(
    arrival: Arrival,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
    scope: CoroutineScope,
    quiet: () -> Boolean,
): String? {
    val lists = dependencies.taskLists.lists().first()
    val current = dependencies.shopping.lastListId.first()
    val listId = current?.takeIf { it in arrival.lists }
        ?: arrival.lists.firstOrNull { id -> lists.any { it.localId == id } }
    val list = lists.firstOrNull { it.localId == listId }?.takeIf { quiet() } ?: return null
    dependencies.shopping.setLastListId(list.localId)
    backStack.showArea(Area.SHOPPING, scope, dependencies.shopping)
    return list.name.orEmpty()
}
