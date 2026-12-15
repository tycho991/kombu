package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.report.TrackScreen
import io.github.tycho991.kombu.report.screen
import io.github.tycho991.kombu.ui.cooking.CookingRoute
import io.github.tycho991.kombu.ui.cooking.CookingViewModel
import io.github.tycho991.kombu.ui.household.TagRequest
import io.github.tycho991.kombu.ui.login.LoginRoute
import io.github.tycho991.kombu.ui.login.LoginViewModel
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.Route
import io.github.tycho991.kombu.ui.navigation.closeFrom
import io.github.tycho991.kombu.ui.navigation.finishSignIn
import io.github.tycho991.kombu.ui.navigation.newAttempt
import io.github.tycho991.kombu.ui.navigation.openCookingFromOutside
import io.github.tycho991.kombu.ui.navigation.openFrom
import io.github.tycho991.kombu.ui.navigation.openLinkImport
import io.github.tycho991.kombu.ui.navigation.root
import io.github.tycho991.kombu.ui.navigation.showArea
import io.github.tycho991.kombu.ui.navigation.showAreaFrom
import io.github.tycho991.kombu.ui.navigation.showHouseholdFromOutside
import io.github.tycho991.kombu.ui.recipes.conflict.ConflictRoute
import io.github.tycho991.kombu.ui.recipes.conflict.ConflictViewModel
import io.github.tycho991.kombu.ui.recipes.detail.RecipeDetailRoute
import io.github.tycho991.kombu.ui.recipes.detail.RecipeDetailViewModel
import io.github.tycho991.kombu.ui.recipes.detail.RecipePlanning
import io.github.tycho991.kombu.ui.recipes.editor.RecipeEditorRoute
import io.github.tycho991.kombu.ui.recipes.editor.RecipeEditorViewModel
import io.github.tycho991.kombu.ui.recipes.list.RecipeListRoute
import io.github.tycho991.kombu.ui.recipes.list.RecipeListViewModel
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingViewModel
import io.github.tycho991.kombu.ui.report.ReporterHost
import kotlinx.coroutines.flow.first
import io.github.tycho991.kombu.bugreport.Area as ReportArea
import io.github.tycho991.kombu.bugreport.Screen as ReportScreen

/**
 * The top level of the UI: loading, login, or the signed-in screens, following the account state. Signing out
 * leaves the signed-in part, so its back stack starts again at the recipe list after the next login.
 */
@Composable
fun KombuApp(dependencies: KombuDependencies, link: AppLink? = null, onLinkHandled: () -> Unit = {}) {
    val factory =
        viewModelFactory {
            initializer {
                MainViewModel(
                    dependencies.accounts,
                    dependencies.status,
                    dependencies.taskStatus,
                    dependencies.shopping.lastArea,
                )
            }
            initializer { LoginViewModel(dependencies.accounts, createSavedStateHandle()) }
        }
    val main: MainViewModel = viewModel(factory = factory)
    val state by main.state.collectAsStateWithLifecycle()
    // The reporter wraps the login and the signed-in screens alike (design D8 of in-app-bug-reporter). Its dialogs
    // count as open screens too (design D6 of store-detection).
    CompositionLocalProvider(LocalBusyScreens provides dependencies.busy) {
        ReporterHost(dependencies.reporting) {
            when (val current = state) {
                MainUiState.Loading -> {
                    TrackScreen(ReportScreen.STARTING)
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }

                is MainUiState.SignedOut -> {
                    val login = viewModel<LoginViewModel>(factory = factory)
                    val loginState by login.state.collectAsStateWithLifecycle()
                    TrackScreen(loginState.step.screen())
                    LoginRoute(
                        viewModel = login,
                        offlineLogoutNotice = current.offlineLogoutNotice,
                        onDismissNotice = main::dismissOfflineLogoutNotice,
                    )
                }

                is MainUiState.SignedIn -> SignedIn(current, main, dependencies, link, onLinkHandled)
            }
        }
    }
}

/**
 * The signed-in screens on a Navigation 3 back stack whose root is the area used last (design D1 of shopping-list).
 * The navigation bar is shown only on the area roots; switching areas replaces the back stack with the other root.
 */
@Composable
private fun SignedIn(
    current: MainUiState.SignedIn,
    main: MainViewModel,
    dependencies: KombuDependencies,
    link: AppLink?,
    onLinkHandled: () -> Unit,
) {
    val backStack = rememberNavBackStack(current.startArea.root)
    TrackScreen((backStack.lastOrNull() as? Route).screen())
    val scope = rememberCoroutineScope()
    // The area whose root is on top, and the area bar only when that root is the only screen: switching areas
    // replaces the whole back stack, so a household area a tag opened above other screens must not offer it (design
    // D5 of tag-scan-keeps-screens).
    val root = when (backStack.lastOrNull()) {
        Route.RecipeList -> Area.RECIPES
        is Route.Plan -> Area.PLAN
        Route.ShoppingList -> Area.SHOPPING
        is Route.Household -> Area.HOUSEHOLD
        else -> null
    }
    val area = root.takeIf { backStack.size == 1 }
    val open: (Area) -> Unit = { target ->
        if (target != area) backStack.showArea(target, scope, dependencies.shopping)
    }
    val snackbars = remember { SnackbarHostState() }
    val resources = LocalResources.current
    StoreArrivals(dependencies, backStack, snackbars)
    // Says once which version runs after an update (spec app-updates, "After an update").
    LaunchedEffect(Unit) {
        dependencies.updates?.takeUpdatedVersion()?.let {
            // Long and with an action, so that it outlasts the start screen that covers its first moment.
            snackbars.showSnackbar(
                resources.getString(R.string.update_updated, it),
                actionLabel = resources.getString(R.string.update_updated_ok),
                duration = SnackbarDuration.Long,
            )
        }
    }
    Scaffold(
        bottomBar = {
            when {
                area != null -> AreaBar(selected = area, onSelect = open)

                // A root without the bar still keeps its input clear of the system navigation, as the bar does
                // (design D2 of thumb-reach-layout).
                root != null -> Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        },
        // On an area's root, the area shows these messages above its bottom bar instead.
        snackbarHost = { if (root == null) SnackbarHost(snackbars) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        CompositionLocalProvider(LocalAppSnackbars provides snackbars) {
            SignedInScreens(
                current,
                main,
                dependencies,
                backStack,
                link,
                onLinkHandled,
                Modifier.padding(padding).consumeWindowInsets(padding),
            )
        }
    }
}

/** Opens what a link from outside the app asks for, once, then reports it handled (spec navigation). */
@Composable
private fun OpenLinks(
    link: AppLink?,
    backStack: NavBackStack<NavKey>,
    dependencies: KombuDependencies,
    onLinkHandled: () -> Unit,
) {
    LaunchedEffect(link) {
        when (link) {
            null -> return@LaunchedEffect

            is AppLink.Cooking -> openCooking(link, backStack, dependencies)

            // A shared recipe opens the editor with its draft (design D5 of recipe-share-import), always an editor of
            // its own, so that an earlier one keeps its edits (design D3 of outside-link-guards).
            is AppLink.Import -> backStack.add(Route.RecipeEditor(sharedText = link.text, attempt = newAttempt()))

            // A shared link starts the link import (design D2 of recipe-from-link).
            is AppLink.ImportLink -> backStack.openLinkImport(link.url)

            // A scanned tag shows the household area, which acts on it (design D3 of chores-by-tag).
            is AppLink.ChoreTag -> showTag(TagRequest.Chore(link.uid), backStack, dependencies)

            is AppLink.RoomTag -> showTag(TagRequest.Room(link.name), backStack, dependencies)

            AppLink.UnknownTag -> showTag(TagRequest.Unknown, backStack, dependencies)
        }
        onLinkHandled()
    }
}

/** Leaves [request] for the household area and shows it (design D3 of chores-by-tag). */
private fun showTag(request: TagRequest, backStack: NavBackStack<NavKey>, dependencies: KombuDependencies) {
    dependencies.householdRequests.send(request)
    backStack.showHouseholdFromOutside()
}

@Composable
@Suppress("LongParameterList") // The signed-in part passes its state and the shared back stack on as they are.
private fun SignedInScreens(
    current: MainUiState.SignedIn,
    main: MainViewModel,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
    link: AppLink?,
    onLinkHandled: () -> Unit,
    modifier: Modifier,
) {
    OpenLinks(link, backStack, dependencies, onLinkHandled)
    val showAppMessage = rememberAppMessages()
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        // The system back gesture always means the top screen (design D4 of navigation-guards).
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Route.RecipeList> { RecipeListEntry(dependencies, backStack) }
            entry<Route.Plan> { key -> PlanEntry(key, dependencies, backStack) }
            entry<Route.PlanCalendars> { key -> PlanCalendarsEntry(key, dependencies, backStack) }
            entry<Route.MealConflict> { key -> MealConflictEntry(key, dependencies) { backStack.closeFrom(key) } }
            entry<Route.SlotTimes> { key -> SlotTimesEntry(dependencies) { backStack.closeFrom(key) } }
            entry<Route.ShoppingList> { ShoppingListEntry(dependencies, backStack) }
            entry<Route.ManageLists> { key -> ManageListsEntry(key, dependencies, backStack) }
            entry<Route.Categories> { key -> CategoriesEntry(key, dependencies) { backStack.closeFrom(key) } }
            entry<Route.TaskConflict> { key -> TaskConflictEntry(key, dependencies) { backStack.closeFrom(key) } }
            entry<Route.Household> { key -> HouseholdEntry(key, dependencies, backStack) }
            entry<Route.ChoreLists> { key -> ChoreListsEntry(key, dependencies, backStack) }
            entry<Route.Fairness> { key -> FairnessEntry(dependencies) { backStack.closeFrom(key) } }
            entry<Route.Share> { key -> ShareEntry(key, dependencies) { backStack.closeFrom(key) } }
            entry<Route.RecipeDetail> { key -> RecipeDetailEntry(key, dependencies, backStack) }
            entry<Route.RecipeEditor> { key -> RecipeEditorEntry(key, dependencies, backStack) }
            entry<Route.LinkImport> { key -> LinkImportEntry(key, dependencies, backStack, showAppMessage) }
            entry<Route.Conflict> { key -> ConflictEntry(key, dependencies, backStack) }
            entry<Route.Cooking> { key -> CookingEntry(key, dependencies, backStack) }
            entry<Route.Account> { key -> AccountEntry(current, main, dependencies) { backStack.closeFrom(key) } }
            entry<Route.SignInAgain> {
                val signInAgain = viewModelFactory {
                    initializer {
                        LoginViewModel(
                            dependencies.accounts,
                            createSavedStateHandle(),
                            true,
                            current.server,
                        )
                    }
                }
                LoginRoute(
                    viewModel = viewModel<LoginViewModel>(factory = signInAgain),
                    offlineLogoutNotice = false,
                    onDismissNotice = {},
                    // Only a finished sign-in calls this, once: it closes every sign-in screen wherever it is, so
                    // that neither a screen from outside on top nor an earlier sign-in below is left open.
                    onFinished = { backStack.finishSignIn() },
                )
            }
        },
    )
}

@Composable
private fun RecipeListEntry(dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val locale = LocalConfiguration.current.locales[0]
    val list = viewModel<RecipeListViewModel>(
        factory = viewModelFactory {
            initializer {
                RecipeListViewModel(
                    recipes = dependencies.recipes,
                    preferences = dependencies.browse,
                    status = dependencies.status,
                    running = dependencies.sync.running,
                    saved = createSavedStateHandle(),
                    locale = locale,
                    plannedTimes = dependencies.meals.recipeTimes(),
                    clock = dependencies.clock,
                )
            }
        },
    )
    RecipeListRoute(
        viewModel = list,
        onOpenRecipe = { backStack.openFrom(Route.RecipeList, Route.RecipeDetail(it)) },
        onCreate = { backStack.openFrom(Route.RecipeList, Route.RecipeEditor()) },
        onOpenSettings = { backStack.openFrom(Route.RecipeList, Route.Account()) },
        onSyncNow = dependencies.sync::syncNow,
        onSignInAgain = { backStack.openFrom(Route.RecipeList, Route.SignInAgain()) },
        onImportLink = { backStack.openLinkImport(it, from = Route.RecipeList) },
    )
}

@Composable
private fun RecipeDetailEntry(
    key: Route.RecipeDetail,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
) {
    val locale = LocalConfiguration.current.locales[0]
    val detail = viewModel<RecipeDetailViewModel>(
        factory = viewModelFactory {
            initializer {
                RecipeDetailViewModel(
                    localId = key.localId,
                    recipes = dependencies.recipes,
                    saved = createSavedStateHandle(),
                    locale = locale,
                    initialServings = key.servings,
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
    RecipeDetailRoute(
        viewModel = detail,
        onBack = { backStack.closeFrom(key) },
        // The recipe was deleted or removed by a sync: leave its view (design D10).
        onClose = { backStack.remove(key) },
        onEdit = { backStack.openFrom(key, Route.RecipeEditor(key.localId)) },
        onResolve = { backStack.openFrom(key, Route.Conflict(key.localId)) },
        onCook = { servings -> backStack.openFrom(key, Route.Cooking(key.localId, servings)) },
        shopping = shopping,
        onOpenList = { backStack.showAreaFrom(key, Area.SHOPPING, scope, dependencies.shopping) },
        planning = RecipePlanning(
            viewModel = planning,
            onShowPlan = { day ->
                backStack.showAreaFrom(key, Area.PLAN, scope, dependencies.shopping, Route.Plan(day.toEpochDay()))
            },
            onChooseCalendar = { backStack.openFrom(key, Route.PlanCalendars()) },
        ),
    )
}

@Composable
private fun CookingEntry(key: Route.Cooking, dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val locale = LocalConfiguration.current.locales[0]
    val cooking = viewModel<CookingViewModel>(
        factory = viewModelFactory {
            initializer {
                CookingViewModel(
                    key.localId,
                    key.servings,
                    key.step,
                    dependencies.recipes,
                    dependencies.timers,
                    createSavedStateHandle(),
                    locale,
                    clock = dependencies.clock,
                    recordError = { dependencies.errorLog?.caught(it, ReportArea.RECIPES) },
                )
            }
        },
    )
    // Leaving ends the cooking session; its ticks go with the entry (spec "Ticking off ingredients").
    CookingRoute(viewModel = cooking, onClose = { backStack.remove(key) })
}

@Composable
private fun ConflictEntry(key: Route.Conflict, dependencies: KombuDependencies, backStack: NavBackStack<NavKey>) {
    val conflict = viewModel<ConflictViewModel>(
        factory = viewModelFactory { initializer { ConflictViewModel(key.localId, dependencies.recipes) } },
    )
    ConflictRoute(viewModel = conflict, onBack = { backStack.closeFrom(key) }, onDone = { backStack.remove(key) })
}

@Composable
private fun RecipeEditorEntry(
    key: Route.RecipeEditor,
    dependencies: KombuDependencies,
    backStack: NavBackStack<NavKey>,
) {
    val locale = LocalConfiguration.current.locales[0]
    val editor = viewModel<RecipeEditorViewModel>(
        factory = viewModelFactory {
            initializer {
                RecipeEditorViewModel(
                    key.localId,
                    dependencies.recipes,
                    createSavedStateHandle(),
                    locale,
                    key.sharedText,
                    key.linkDraft,
                    recordError = { dependencies.errorLog?.caught(it, ReportArea.RECIPES) },
                )
            }
        },
    )
    RecipeEditorRoute(viewModel = editor, onDone = { backStack.remove(key) })
}

/**
 * A timer notification opens cooking mode at its step, above the recipe view (design D6 of cooking-mode), without a
 * second equal screen (design D2 of outside-link-guards). A recipe deleted meanwhile opens nothing.
 */
private suspend fun openCooking(
    link: AppLink.Cooking,
    backStack: NavBackStack<NavKey>,
    dependencies: KombuDependencies,
) {
    val exists = dependencies.recipes.recipe(link.localId).first() != null
    if (exists) backStack.openCookingFromOutside(link.localId, link.step)
}
