package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.ui.household.ChoreListsRoute
import io.github.tycho991.kombu.ui.household.ChoreListsViewModel
import io.github.tycho991.kombu.ui.household.FairnessRoute
import io.github.tycho991.kombu.ui.household.FairnessViewModel
import io.github.tycho991.kombu.ui.household.HouseholdRoute
import io.github.tycho991.kombu.ui.household.HouseholdViewModel
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.closeFrom
import io.github.tycho991.kombu.ui.navigation.openFrom
import io.github.tycho991.kombu.ui.navigation.replaceFrom

/* The entries of the household area on the signed-in back stack (design D12 of household-chores). */

@Composable
internal fun HouseholdEntry(key: Route.Household, dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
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
                    requests = dependencies.householdRequests,
                    preferences = dependencies.household,
                )
            }
        },
    )
    HouseholdRoute(
        viewModel = household,
        onTop = backStack.lastOrNull() == key,
        tagWriter = dependencies.tagWriter,
        onChooseList = { backStack.openFrom(key, Route.ChoreLists()) },
        onOpenSettings = { backStack.openFrom(key, Route.Account()) },
        // A chore in conflict opens the conflict view of tasks (design D12).
        onOpenConflict = { backStack.openFrom(key, Route.TaskConflict(it)) },
        onFairness = { backStack.openFrom(key, Route.Fairness()) },
        onSignInAgain = { backStack.openFrom(key, Route.SignInAgain()) },
        // Only a household area above other screens has a way back (design D5 of tag-scan-keeps-screens).
        onBack = { backStack.closeFrom(key) }.takeIf { backStack.firstOrNull() != key },
    )
}

@Composable
internal fun ChoreListsEntry(key: Route.ChoreLists, dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val lists = viewModel<ChoreListsViewModel>(
        factory = viewModelFactory { initializer { ChoreListsViewModel(dependencies.choreLists, dependencies.sync) } },
    )
    ChoreListsRoute(
        lists,
        onBack = { backStack.closeFrom(key) },
        onShare = { href, name -> backStack.openFrom(key, Route.Share(href, name, ShareKind.CHORE_LIST)) },
        // The choice screen closes after a choice, so the share screen takes its place (design D4 of list-sharing).
        onShareNew = { href, name -> backStack.replaceFrom(key, Route.Share(href, name, ShareKind.CHORE_LIST)) },
    )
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
