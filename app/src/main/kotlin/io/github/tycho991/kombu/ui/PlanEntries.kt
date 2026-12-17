package io.github.tycho991.kombu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.closeFrom
import io.github.tycho991.kombu.ui.navigation.openFrom
import io.github.tycho991.kombu.ui.navigation.replaceFrom
import io.github.tycho991.kombu.ui.navigation.showAreaFrom
import io.github.tycho991.kombu.ui.plan.MealConflictRoute
import io.github.tycho991.kombu.ui.plan.MealConflictViewModel
import io.github.tycho991.kombu.ui.plan.PlanCalendarsRoute
import io.github.tycho991.kombu.ui.plan.PlanCalendarsViewModel
import io.github.tycho991.kombu.ui.plan.PlanRoute
import io.github.tycho991.kombu.ui.plan.PlanViewModel
import io.github.tycho991.kombu.ui.plan.SlotTimesRoute
import io.github.tycho991.kombu.ui.plan.SlotTimesViewModel
import io.github.tycho991.kombu.ui.recipes.plan.PlanRecipeViewModel
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingViewModel
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/* The entries of the plan area on the signed-in back stack (design D9 of meal-plan). */

@Composable
internal fun PlanEntry(key: Route.Plan, dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val locale = LocalConfiguration.current.locales[0]
    val plan = viewModel<PlanViewModel>(
        factory = viewModelFactory {
            initializer {
                PlanViewModel(
                    meals = dependencies.meals,
                    calendars = dependencies.planCalendars,
                    recipes = dependencies.recipes,
                    sync = dependencies.sync,
                    status = dependencies.mealStatus,
                    saved = createSavedStateHandle(),
                    locale = locale,
                    clock = dependencies.clock,
                    zone = dependencies.zone,
                    initialDay = key.day?.let(LocalDate::ofEpochDay),
                    background = dependencies.background,
                    plannedTimes = dependencies.meals.recipeTimes(),
                )
            }
        },
    )
    val shopping = viewModel<RecipeShoppingViewModel>(
        factory = viewModelFactory {
            initializer {
                RecipeShoppingViewModel(
                    tasks = dependencies.tasks,
                    taskLists = dependencies.taskLists,
                    preferences = dependencies.shopping,
                    sync = dependencies.sync,
                    catalogs = dependencies.catalogs,
                    locale = locale,
                )
            }
        },
    )
    val planning = planRecipeViewModel(dependencies)
    val scope = rememberCoroutineScope()
    PlanRoute(
        viewModel = plan,
        onChooseCalendar = { backStack.openFrom(key, Route.PlanCalendars()) },
        onMealTimes = { backStack.openFrom(key, Route.SlotTimes()) },
        onOpenSettings = { backStack.openFrom(key, Route.Account()) },
        onOpenConflict = { backStack.openFrom(key, Route.MealConflict(it)) },
        onOpenRecipe = { localId, servings -> backStack.openFrom(key, Route.RecipeDetail(localId, servings)) },
        onSignInAgain = { backStack.openFrom(key, Route.SignInAgain()) },
        shopping = shopping,
        onOpenList = { backStack.showAreaFrom(key, Area.SHOPPING, scope, dependencies.shopping) },
        planning = planning,
    )
}

@Composable
internal fun PlanCalendarsEntry(
    key: Route.PlanCalendars,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
) {
    val label = stringResource(R.string.slot_times_label)
    val color = stringResource(R.string.plan_calendar_color)
    val calendars = viewModel<PlanCalendarsViewModel>(
        factory = viewModelFactory {
            initializer { PlanCalendarsViewModel(dependencies.planCalendars, dependencies.sync, label, color) }
        },
    )
    PlanCalendarsRoute(
        calendars,
        onBack = { backStack.closeFrom(key) },
        onShare = { href, name -> backStack.openFrom(key, Route.Share(href, name, ShareKind.PLAN_CALENDAR)) },
        // The choice screen closes after a choice, so the share screen takes its place (design D4 of list-sharing).
        onShareNew = { href, name -> backStack.replaceFrom(key, Route.Share(href, name, ShareKind.PLAN_CALENDAR)) },
    )
}

@Composable
internal fun MealConflictEntry(key: Route.MealConflict, dependencies: KombuDependencies, back: () -> Unit) {
    val conflict = viewModel<MealConflictViewModel>(
        factory = viewModelFactory {
            initializer {
                MealConflictViewModel(
                    localId = key.localId,
                    meals = dependencies.meals,
                    calendars = dependencies.planCalendars,
                    recipes = dependencies.recipes,
                    sync = dependencies.sync,
                    server = { dependencies.accounts.account.first()?.server?.url },
                    zone = dependencies.zone,
                )
            }
        },
    )
    MealConflictRoute(conflict, onClose = back)
}

@Composable
internal fun SlotTimesEntry(dependencies: KombuDependencies, back: () -> Unit) {
    val label = stringResource(R.string.slot_times_label)
    val times = viewModel<SlotTimesViewModel>(
        factory = viewModelFactory { initializer { SlotTimesViewModel(dependencies.planCalendars, label) } },
    )
    SlotTimesRoute(times, onBack = back)
}

/**
 * The view model that plans a recipe for a day and slot, scoped to the entry that asks: the recipe view, or the plan
 * for its bottom field (design D9 of meal-plan, design D4 of unified-input-bar).
 */
@Composable
internal fun planRecipeViewModel(dependencies: KombuDependencies): PlanRecipeViewModel = viewModel(
    factory = viewModelFactory {
        initializer {
            PlanRecipeViewModel(
                meals = dependencies.meals,
                calendars = dependencies.planCalendars,
                recipes = dependencies.recipes,
                sync = dependencies.sync,
                clock = dependencies.clock,
                zone = dependencies.zone,
            )
        }
    },
)
