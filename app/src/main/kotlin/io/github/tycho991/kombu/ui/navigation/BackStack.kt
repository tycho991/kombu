package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * The rules for moving between the signed-in screens (spec navigation, design D1 of navigation-guards). During a
 * transition the outgoing screen still takes taps, so every tap that navigates names the screen it was made on and acts
 * only while that screen is on top. Links from outside the app do not go through these guards; they open their screens
 * with an attempt of their own instead, through [openRecipeFromOutside], [openCookingFromOutside] and [openLinkImport]
 * (design D1 of outside-link-guards).
 */

/**
 * Opens [route] from the screen [from], but only while [from] is on top. A tap on a screen that slides or fades out, or
 * a second tap on the same screen, then opens nothing (spec navigation, "A tap opens a screen only from the screen on
 * top"). When an equal screen is open further down, [route] opens with an attempt of its own, and the screens further
 * down stay as they are (design D2 of no-equal-keys).
 */
internal fun NavBackStack<NavKey>.openFrom(from: NavKey, route: Route) {
    if (lastOrNull() == from) add(unique(route))
}

/**
 * Replaces the screen [from] with [route], but only while [from] is on top: back from [route] then leads to the screen
 * below [from], as after a choice screen that closes itself (design D4 of list-sharing). Like [openFrom], it gives
 * [route] an attempt of its own when an equal screen is open further down.
 */
internal fun NavBackStack<NavKey>.replaceFrom(from: NavKey, route: Route) {
    if (lastOrNull() != from) return
    add(unique(route))
    removeAt(lastIndex - 1)
}

/** [route], or a copy of it with an attempt of its own when an equal key is on the back stack already. */
private fun NavBackStack<NavKey>.unique(route: Route): Route = if (route in this) route.again() else route

/**
 * Closes the screen [key], but only while it is on top and not the only screen. A second tap on a back arrow then never
 * closes the screen below or empties the back stack (spec navigation, "Back closes only its own screen").
 */
internal fun NavBackStack<NavKey>.closeFrom(key: NavKey) {
    if (size > 1 && lastOrNull() == key) removeAt(lastIndex)
}

/**
 * Closes every "Sign in again" screen once one of them has signed in: a tap may have opened a second one above the
 * first (design D5 of no-equal-keys), and the stored login is fine again for both.
 */
internal fun NavBackStack<NavKey>.finishSignIn() {
    removeAll { it is Route.SignInAgain }
}

/**
 * Switches to [target] from inside the screen [from], as [showArea] does, but only while [from] is on top (spec
 * navigation, "Switching areas from inside a screen").
 */
internal fun NavBackStack<NavKey>.showAreaFrom(
    from: NavKey,
    target: Area,
    scope: CoroutineScope,
    preferences: ShoppingPreferences,
    root: Route = target.root,
) {
    if (lastOrNull() == from) showArea(target, scope, preferences, root)
}

/**
 * Switches to [target] as the area bar does: remembers it in [preferences] as the area used last and makes [root], its
 * root by default, the only screen. The area bar calls it directly, because it stays on screen during a switch.
 */
internal fun NavBackStack<NavKey>.showArea(
    target: Area,
    scope: CoroutineScope,
    preferences: ShoppingPreferences,
    root: Route = target.root,
) {
    scope.launch { preferences.setLastArea(target) }
    add(root)
    while (size > 1) removeAt(0)
}

/**
 * Shows the household area for a scanned tag, a link from outside the app (navigation spec, design D3 of
 * chores-by-tag): when the area is on the back stack, the screens above it close; otherwise it opens above the
 * current screen, so that back returns there. The back stack never holds it twice.
 */
internal fun NavBackStack<NavKey>.showHouseholdFromOutside() {
    val index = indexOf(Route.Household)
    if (index < 0) {
        add(Route.Household)
    } else {
        while (size > index + 1) removeAt(lastIndex)
    }
}

/**
 * Opens the link import of [url] afresh, with an attempt of its own, so that the back stack never holds two equal keys
 * and no state of an earlier import is reused. An earlier import of the same link is closed, whatever its state, as if
 * the user had cancelled it: a link shared again after a failure is loaded again, and a recipe Cookbook has already
 * stored arrives with the next sync.
 *
 * A tap passes the screen it was made on as [from] and opens the import only while that screen is on top; a link from
 * outside the app passes `null` and always opens it.
 */
internal fun NavBackStack<NavKey>.openLinkImport(url: String, from: NavKey? = null) {
    if (from != null && lastOrNull() != from) return
    removeAll { it is Route.LinkImport && it.url == url }
    add(Route.LinkImport(url, attempt = newAttempt()))
}

/**
 * Opens the view of the recipe [localId] for a link from outside the app, which is not held back by the screen on top
 * (spec navigation, design D1 of outside-link-guards). A view of that recipe on top, with any servings, stays and gets
 * no second one. Otherwise a new view opens with an attempt of its own, so that its key equals no view further down:
 * Navigation 3 keeps saved state and view models per key. The screens further down stay where they are.
 */
internal fun NavBackStack<NavKey>.openRecipeFromOutside(localId: Long) {
    val top = lastOrNull()
    if (top is Route.RecipeDetail && top.localId == localId) return
    add(Route.RecipeDetail(localId, attempt = newAttempt()))
}

/**
 * Opens cooking mode of the recipe [localId] at [step] for a timer notification, above the view of that recipe (design
 * D2 of outside-link-guards). Nothing happens while cooking mode of the recipe is on top. Otherwise the recipe view
 * opens through [openRecipeFromOutside], and cooking mode opens above it at the servings in the view's key, with an
 * attempt of its own.
 */
internal fun NavBackStack<NavKey>.openCookingFromOutside(localId: Long, step: Int?) {
    val top = lastOrNull()
    if (top is Route.Cooking && top.localId == localId) return
    openRecipeFromOutside(localId)
    val servings = (lastOrNull() as? Route.RecipeDetail)?.servings
    add(Route.Cooking(localId, servings = servings, step = step, attempt = newAttempt()))
}

/** The root screen of an area. */
internal val Area.root: Route
    get() = when (this) {
        Area.RECIPES -> Route.RecipeList
        Area.PLAN -> Route.Plan()
        Area.SHOPPING -> Route.ShoppingList
        Area.HOUSEHOLD -> Route.Household
    }
