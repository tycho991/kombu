package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.stores.StoreOrderSource
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.closeFrom
import io.github.tycho991.kombu.ui.navigation.openFrom
import io.github.tycho991.kombu.ui.shopping.CategoriesRoute
import io.github.tycho991.kombu.ui.shopping.CategoriesViewModel
import io.github.tycho991.kombu.ui.shopping.ManageListsRoute
import io.github.tycho991.kombu.ui.shopping.ManageListsViewModel
import io.github.tycho991.kombu.ui.shopping.ShoppingListRoute
import io.github.tycho991.kombu.ui.shopping.ShoppingListViewModel
import io.github.tycho991.kombu.ui.shopping.TaskConflictRoute
import io.github.tycho991.kombu.ui.shopping.TaskConflictViewModel
import io.github.tycho991.kombu.ui.stores.StoreTop

/* The entries of the shopping area on the signed-in back stack (design D1 of shopping-list). */

@Composable
internal fun ManageListsEntry(
    key: Route.ManageLists,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
) {
    val lists = viewModel<ManageListsViewModel>(
        factory = viewModelFactory { initializer { ManageListsViewModel(dependencies.taskLists, dependencies.sync) } },
    )
    ManageListsRoute(
        lists,
        onBack = { backStack.closeFrom(key) },
        onShare = { href, name -> backStack.openFrom(key, Route.Share(href, name, ShareKind.SHOPPING_LIST)) },
    )
}

@Composable
internal fun CategoriesEntry(key: Route.Categories, dependencies: KombuDependencies, back: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val categories = viewModel<CategoriesViewModel>(
        factory = viewModelFactory {
            initializer {
                CategoriesViewModel(
                    listId = key.listId,
                    tasks = dependencies.tasks,
                    taskLists = dependencies.taskLists,
                    preferences = dependencies.shopping,
                    catalogs = dependencies.catalogs,
                    locale = locale,
                    sync = dependencies.sync,
                )
            }
        },
    )
    CategoriesRoute(categories, onBack = back)
}

@Composable
internal fun TaskConflictEntry(key: Route.TaskConflict, dependencies: KombuDependencies, back: () -> Unit) {
    val conflict = viewModel<TaskConflictViewModel>(
        factory = viewModelFactory {
            initializer { TaskConflictViewModel(key.localId, dependencies.tasks, dependencies.sync, dependencies.zone) }
        },
    )
    TaskConflictRoute(conflict, onClose = back)
}

@Composable
internal fun ShoppingListEntry(dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val locale = LocalConfiguration.current.locales[0]
    val shopping = viewModel<ShoppingListViewModel>(
        factory = viewModelFactory {
            initializer {
                ShoppingListViewModel(
                    tasks = dependencies.tasks,
                    taskLists = dependencies.taskLists,
                    preferences = dependencies.shopping,
                    sync = dependencies.sync,
                    status = dependencies.taskStatus,
                    catalogs = dependencies.catalogs,
                    locale = locale,
                    clock = dependencies.clock,
                    stores = dependencies.stores ?: StoreOrderSource.None,
                )
            }
        },
    )
    ShoppingListRoute(
        viewModel = shopping,
        onManageLists = { backStack.openFrom(Route.ShoppingList, Route.ManageLists()) },
        onOpenSettings = { backStack.openFrom(Route.ShoppingList, Route.Account()) },
        onManageCategories = { backStack.openFrom(Route.ShoppingList, Route.Categories(it)) },
        onOpenConflict = { backStack.openFrom(Route.ShoppingList, Route.TaskConflict(it)) },
        onSignInAgain = { backStack.openFrom(Route.ShoppingList, Route.SignInAgain()) },
        storeTop = { list, editable, sorted ->
            dependencies.stores?.let {
                StoreTop(
                    it,
                    list,
                    editable,
                    sorted,
                    afterChange = dependencies.sync::afterLocalChange,
                )
            }
        },
    )
}
