package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

/*
 * The rules for moving between the signed-in screens (spec navigation, design D1 of navigation-guards). During a
 * transition the outgoing screen still takes taps, so every tap that navigates names the screen it was made on and acts
 * only while that screen is on top. Links from outside the app do not go through these guards; they open their screens
 * through [openFromOutside] instead (design D1 of outside-link-guards).
 */

/**
 * Opens [route] from the screen [from], but only while [from] is on top. A tap on a screen that slides or fades out, or
 * a second tap on the same screen, then opens nothing (spec navigation, "A tap opens a screen only from the screen on
 * top").
 */
internal fun NavBackStack<NavKey>.openFrom(from: NavKey, route: NavKey) {
    if (lastOrNull() == from) add(route)
}

/**
 * Closes the screen [key], but only while it is on top and not the only screen. A second tap on a back arrow then never
 * closes the screen below or empties the back stack (spec navigation, "Back closes only its own screen").
 */
internal fun NavBackStack<NavKey>.closeFrom(key: NavKey) {
    if (size > 1 && lastOrNull() == key) removeAt(lastIndex)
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

/** A new attempt for a screen opened from outside, unique so that its key equals no other on the back stack. */
internal fun newAttempt(): String = UUID.randomUUID().toString()

/**
 * Opens [route] for a link from outside the app, which is not held back by the screen on top (spec navigation, "Links
 * from outside never open a screen twice", design D1 of outside-link-guards). An equal screen further down moves to the
 * top instead of being added again, so the back stack never holds two equal keys: Navigation 3 keeps saved state and
 * view models per key.
 *
 * Only screens without edits of the user go through it. Such a screen moved to the top may lose its scroll position.
 */
internal fun NavBackStack<NavKey>.openFromOutside(route: NavKey) {
    for (index in lastIndex - 1 downTo 0) {
        if (this[index] == route) removeAt(index)
    }
    if (lastOrNull() != route) add(route)
}

/**
 * Opens the view of the recipe [localId] for a link from outside the app (design D1 of outside-link-guards). A view of
 * that recipe already on the back stack counts whatever its servings: the one nearest the top stays or moves to the top
 * with its key, so it keeps its servings, and any other view of the recipe is removed. Without one, a new view opens.
 */
internal fun NavBackStack<NavKey>.openRecipeFromOutside(localId: Long) {
    val isView = { key: NavKey -> key is Route.RecipeDetail && key.localId == localId }
    val view = lastOrNull(isView) ?: Route.RecipeDetail(localId)
    for (index in lastIndex - 1 downTo 0) {
        if (isView(this[index])) removeAt(index)
    }
    if (lastOrNull() != view) add(view)
}

/**
 * Opens cooking mode of the recipe [localId] at [step] for a timer notification, above the view of that recipe (design
 * D2 of outside-link-guards). Nothing happens while cooking mode of the recipe is on top. Otherwise the recipe view
 * opens through [openRecipeFromOutside], so a view of the recipe on top, with any servings, gets no second one.
 */
internal fun NavBackStack<NavKey>.openCookingFromOutside(localId: Long, step: Int?) {
    val top = lastOrNull()
    if (top is Route.Cooking && top.localId == localId) return
    openRecipeFromOutside(localId)
    openFromOutside(Route.Cooking(localId, step = step))
}

/** The root screen of an area. */
internal val Area.root: Route
    get() = when (this) {
        Area.RECIPES -> Route.RecipeList
        Area.PLAN -> Route.Plan()
        Area.SHOPPING -> Route.ShoppingList
        Area.HOUSEHOLD -> Route.Household
    }
