package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.sharing.ShareKind
import kotlinx.serialization.Serializable

/**
 * The destinations of the signed-in part of the app (design D1 of recipe-browse-edit). The back stack is a list of
 * these keys; they are serialisable, so the stack survives configuration changes and process death.
 */
@Serializable
sealed interface Route : NavKey {
    /** The recipe list, the root of the back stack in the recipes area. */
    @Serializable
    data object RecipeList : Route

    /** The shopping list, the root of the back stack in the shopping area (design D1 of shopping-list). */
    @Serializable
    data object ShoppingList : Route

    /** Choosing, creating and stopping task lists (design D4 of shopping-list). */
    @Serializable
    data object ManageLists : Route

    /** The categories of the shopping list with [listId] (design D8 of item-details-redesign). */
    @Serializable
    data class Categories(val listId: Long) : Route

    /** The conflict view of the shopping item with [localId] (design D6 of shopping-list). */
    @Serializable
    data class TaskConflict(val localId: Long) : Route

    /**
     * The recipe view of the recipe with [localId], at [servings] when a planned meal opens it and the recipe states
     * servings (spec meal-plan, "Opening a meal's recipe"). A view opened from outside the app has an [attempt] of its
     * own, so that it shares no state with a view of the same recipe further down (design D1 of outside-link-guards);
     * a view opened by a tap keeps the empty default.
     */
    @Serializable
    data class RecipeDetail(val localId: Long, val servings: Int? = null, val attempt: String = "") : Route

    /**
     * The editor for the recipe with [localId], or for a new recipe when it is `null`; a new recipe starts from the
     * draft of [sharedText] when another app shared one (design D6 of recipe-share-import), or from [linkDraft], a
     * recipe read from a page (design D4 of recipe-from-link). An editor opened from outside the app has an [attempt]
     * of its own, so that a draft shared twice opens a second editor and the first keeps its edits (design D3 of
     * outside-link-guards); an editor opened by a tap keeps the empty default.
     */
    @Serializable
    data class RecipeEditor(
        val localId: Long? = null,
        val sharedText: String? = null,
        val linkDraft: String? = null,
        val attempt: String = "",
    ) : Route

    /**
     * The link import of [url]: it loads the page and reads its recipe (design D4 of recipe-from-link). The [attempt],
     * unique for each import, tells a link shared again apart from any earlier import, so that it starts afresh.
     */
    @Serializable
    data class LinkImport(val url: String, val attempt: String = "") : Route

    /** The conflict view of the recipe with [localId]. */
    @Serializable
    data class Conflict(val localId: Long) : Route

    /**
     * Cooking mode for the recipe with [localId], starting with [servings] (the recipe's own when `null`) on the
     * overview, or on [step] (from 1) when a timer notification opens it (design D4 of cooking-mode). Cooking mode
     * opened from a notification has an [attempt] of its own, as the recipe view does (design D2 of
     * outside-link-guards); one opened by a tap keeps the empty default.
     */
    @Serializable
    data class Cooking(val localId: Long, val servings: Int? = null, val step: Int? = null, val attempt: String = "") :
        Route

    /**
     * The week view of the meal plan, the root of the back stack in the plan area, on the week of the epoch day [day]
     * or the current week when it is `null` (design D9 of meal-plan).
     */
    @Serializable
    data class Plan(val day: Long? = null) : Route

    /**
     * The share screen of the task list or calendar of [kind] at [href], shown with its [name] (design D3 of
     * list-sharing); opened only for lists and calendars the account owns.
     */
    @Serializable
    data class Share(val href: String, val name: String?, val kind: ShareKind) : Route

    /** Choosing, creating and stopping the plan calendar (design D8 of meal-plan). */
    @Serializable
    data object PlanCalendars : Route

    /** The conflict view of the meal with [localId] (spec meal-plan, "Conflicts on meals"). */
    @Serializable
    data class MealConflict(val localId: Long) : Route

    /** The slot times of the plan calendar (spec meal-plan, "Changing the slot times"). */
    @Serializable
    data object SlotTimes : Route

    /** The household area with its rooms, the root of the back stack there (design D12 of household-chores). */
    @Serializable
    data object Household : Route

    /** Choosing, creating and stopping the chore list (spec household-chores, "Choosing the chore list"). */
    @Serializable
    data object ChoreLists : Route

    /** How the chores of the last 28 days were shared (spec household-chores, "Fairness view"). */
    @Serializable
    data object Fairness : Route

    /** The account screen with logout. */
    @Serializable
    data object Account : Route

    /** The login for new credentials after the server rejected the stored ones. */
    @Serializable
    data object SignInAgain : Route
}
