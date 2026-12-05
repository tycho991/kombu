package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.recipes.link.LinkImportResult
import io.github.tycho991.kombu.ui.recipes.link.LinkImportRoute
import io.github.tycho991.kombu.ui.recipes.link.LinkImportViewModel
import kotlinx.coroutines.launch

/**
 * Shows a message in the app's message host. The messages outlive the screen that shows them, so that a screen can
 * close with a message.
 */
@Composable
internal fun rememberAppMessages(): (String) -> Unit {
    val scope = rememberCoroutineScope()
    val snackbars = LocalAppSnackbars.current
    return remember(scope, snackbars) { { message -> snackbars?.let { scope.launch { it.showSnackbar(message) } } } }
}

/**
 * Opens the link import of [url], unless it is already open: a link shared again while its import still runs keeps
 * the one entry, since two equal keys would share their state and leave a stale import behind.
 */
internal fun NavBackStack<NavKey>.openLinkImport(url: String) {
    val route = Route.LinkImport(url)
    if (route !in this) add(route)
}

/**
 * The link import of [key]'s link (design D4 and D5 of recipe-from-link). It replaces itself with the editor or the
 * recipe view when it is done, and leaves with a message through [showMessage] when the recipe comes with a later sync.
 */
@Composable
internal fun LinkImportEntry(
    key: Route.LinkImport,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
    showMessage: (String) -> Unit,
) {
    val resources = LocalResources.current
    val import = viewModel<LinkImportViewModel>(
        factory = viewModelFactory {
            initializer { LinkImportViewModel(key.url, dependencies.links, dependencies.recipes, dependencies.sync) }
        },
    )
    LinkImportRoute(
        viewModel = import,
        onResult = { result ->
            backStack.remove(key)
            when (result) {
                is LinkImportResult.Editor -> backStack.add(Route.RecipeEditor(linkDraft = result.draft))

                is LinkImportResult.Recipe -> backStack.add(Route.RecipeDetail(result.localId))

                LinkImportResult.StoredForNextSync ->
                    showMessage(resources.getString(R.string.link_import_stored_for_next_sync))
            }
        },
        onCancel = { backStack.remove(key) },
    )
}
