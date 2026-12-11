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
import io.github.tycho991.kombu.ui.navigation.newAttempt
import io.github.tycho991.kombu.ui.navigation.openRecipeFromOutside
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
 * The link import of [key]'s link (design D4 and D5 of recipe-from-link). It replaces itself with the editor or the
 * recipe view when it is done, and leaves with a message through [showMessage] when the recipe comes with a later sync.
 *
 * Its result counts only while the import is on the back stack (design D4 of outside-link-guards): one the user left,
 * for example while it slides out after back, opens nothing and shows no message. The editor gets an attempt of its
 * own, and the recipe view opens through [openRecipeFromOutside], also with an attempt of its own unless a view of the
 * recipe is on top; the screens below stay in place.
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
            if (!backStack.remove(key)) return@LinkImportRoute
            when (result) {
                is LinkImportResult.Editor ->
                    backStack.add(Route.RecipeEditor(linkDraft = result.draft, attempt = newAttempt()))

                is LinkImportResult.Recipe -> backStack.openRecipeFromOutside(result.localId)

                LinkImportResult.StoredForNextSync ->
                    showMessage(resources.getString(R.string.link_import_stored_for_next_sync))
            }
        },
        onCancel = { backStack.remove(key) },
    )
}
