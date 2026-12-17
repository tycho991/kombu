package io.github.tycho991.kombu.report

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.tycho991.kombu.bugreport.Screen
import io.github.tycho991.kombu.data.sharing.ShareKind
import io.github.tycho991.kombu.ui.login.LoginStep
import io.github.tycho991.kombu.ui.navigation.Route

/**
 * The screen key of a route (design D6 of in-app-bug-reporter): by its type only, never by what it carries, so that
 * no recipe, list or text reaches a report.
 */
@Suppress("CyclomaticComplexMethod") // One branch per route type; exhaustive, so that a new route needs its own key.
fun Route?.screen(): Screen = when (this) {
    null, Route.RecipeList -> Screen.RECIPE_LIST
    is Route.RecipeDetail -> Screen.RECIPE_DETAIL
    is Route.RecipeEditor -> Screen.RECIPE_EDITOR
    is Route.LinkImport -> Screen.LINK_IMPORT
    is Route.Conflict -> Screen.RECIPE_CONFLICT
    is Route.Cooking -> Screen.COOKING
    Route.ShoppingList -> Screen.SHOPPING_LIST
    is Route.ManageLists -> Screen.MANAGE_LISTS
    is Route.Categories -> Screen.CATEGORIES
    is Route.TaskConflict -> Screen.ITEM_CONFLICT
    is Route.Plan -> Screen.PLAN
    is Route.PlanCalendars -> Screen.PLAN_CALENDARS
    is Route.MealConflict -> Screen.MEAL_CONFLICT
    is Route.SlotTimes -> Screen.SLOT_TIMES
    is Route.Household -> Screen.HOUSEHOLD
    is Route.ChoreLists -> Screen.CHORE_LISTS
    is Route.Fairness -> Screen.FAIRNESS
    is Route.Account -> Screen.ACCOUNT
    is Route.SignInAgain -> Screen.SIGN_IN_AGAIN
    is Route.Share -> kind.shareScreen()
}

private fun ShareKind.shareScreen(): Screen = when (this) {
    ShareKind.SHOPPING_LIST -> Screen.SHARE_SHOPPING_LIST
    ShareKind.CHORE_LIST -> Screen.SHARE_CHORE_LIST
    ShareKind.PLAN_CALENDAR -> Screen.SHARE_PLAN_CALENDAR
}

/** The screen key of a step of the login. */
fun LoginStep.screen(): Screen = when (this) {
    LoginStep.ENTER_ADDRESS -> Screen.LOGIN_ADDRESS
    LoginStep.CHECKING_SERVER -> Screen.LOGIN_CHECKING
    LoginStep.WAITING_FOR_APPROVAL -> Screen.LOGIN_WAITING
}

/** The screen shown now, which the report button captures when it is tapped (design D6). */
class ScreenTracker {
    /** The screen shown now. */
    var current: Screen = Screen.STARTING
}

/** The tracker of the reporter host around the app; outside one, a tracker nobody reads. */
val LocalScreenTracker = staticCompositionLocalOf { ScreenTracker() }

/** Tells the reporter host that [screen] is shown, after every composition that shows it. */
@Composable
fun TrackScreen(screen: Screen) {
    val tracker = LocalScreenTracker.current
    SideEffect { tracker.current = screen }
}
