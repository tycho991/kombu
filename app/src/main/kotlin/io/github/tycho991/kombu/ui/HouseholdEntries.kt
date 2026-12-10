package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.ui.household.ChoreListsRoute
import io.github.tycho991.kombu.ui.household.ChoreListsViewModel
import io.github.tycho991.kombu.ui.household.FairnessRoute
import io.github.tycho991.kombu.ui.household.FairnessViewModel
import io.github.tycho991.kombu.ui.household.HouseholdRoute
import io.github.tycho991.kombu.ui.household.HouseholdViewModel
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.openFrom

/* The entries of the household area on the signed-in back stack (design D12 of household-chores). */

@Composable
internal fun HouseholdEntry(dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val locale = LocalConfiguration.current.locales[0]
    val household = viewModel<HouseholdViewModel>(
        factory = viewModelFactory {
            initializer {
                HouseholdViewModel(
                    chores = dependencies.chores,
                    choreLists = dependencies.choreLists,
                    accounts = dependencies.accounts,
                    sync = dependencies.sync,
                    status = dependencies.taskStatus,
                    catalogs = dependencies.choreCatalogs,
                    locale = locale,
                    clock = dependencies.clock,
                    zone = dependencies.zone,
                    withoutSync = dependencies.withoutSync,
                )
            }
        },
    )
    HouseholdRoute(
        viewModel = household,
        onChooseList = { backStack.openFrom(Route.Household, Route.ChoreLists) },
        onOpenSettings = { backStack.openFrom(Route.Household, Route.Account) },
        // A chore in conflict opens the conflict view of tasks (design D12).
        onOpenConflict = { backStack.openFrom(Route.Household, Route.TaskConflict(it)) },
        onFairness = { backStack.openFrom(Route.Household, Route.Fairness) },
        onSignInAgain = { backStack.openFrom(Route.Household, Route.SignInAgain) },
    )
}

@Composable
internal fun ChoreListsEntry(dependencies: KombuDependencies, back: () -> Unit) {
    val lists = viewModel<ChoreListsViewModel>(
        factory = viewModelFactory { initializer { ChoreListsViewModel(dependencies.choreLists, dependencies.sync) } },
    )
    ChoreListsRoute(lists, onBack = back)
}

@Composable
internal fun FairnessEntry(dependencies: KombuDependencies, back: () -> Unit) {
    val fairness = viewModel<FairnessViewModel>(
        factory = viewModelFactory {
            initializer {
                FairnessViewModel(dependencies.choreLists, dependencies.chores, dependencies.clock, dependencies.zone)
            }
        },
    )
    FairnessRoute(fairness, onBack = back)
}
