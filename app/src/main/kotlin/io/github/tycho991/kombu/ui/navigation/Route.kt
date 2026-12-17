package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.sharing.ShareKind
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * The destinations of the signed-in part of the app (design D1 of recipe-browse-edit). The back stack is a list of
 * these keys; they are serialisable, so the stack survives configuration changes and process death.
 */
@Serializable
sealed interface Route : NavKey {
    /**
     * Tells a screen apart from an equal one on the back stack, so that the two share no saved state or view model.
     * Empty for a screen opened the usual way; a fresh value when a link from outside opens it, or when a tap asks for
     * a screen that is already open further down (design D1 of outside-link-guards and of no-equal-keys). The roots of
     * the recipes, plan and shopping areas are never opened twice and always have the empty one.
     */
    val attempt: String

    /** The recipe list, the root of the back stack in the recipes area. */
    @Serializable
    data object RecipeList : Route {
        override val attempt: String get() = ""
    }

    /** The shopping list, the root of the back stack in the shopping area (design D1 of shopping-list). */
    @Serializable
    data object ShoppingList : Route {
        override val attempt: String get() = ""
    }

    /** Choosing, creating and stopping task lists (design D4 of shopping-list). */
    @Serializable
    data class ManageLists(override val attempt: String = "") : Route

    /** The categories of the shopping list with [listId] (design D8 of item-details-redesign). */
    @Serializable
    data class Categories(val listId: Long, override val attempt: String = "") : Route

    /** The conflict view of the shopping item with [localId] (design D6 of shopping-list). */
    @Serializable
    data class TaskConflict(val localId: Long, override val attempt: String = "") : Route

    /**
     * The recipe view of the recipe with [localId], at [servings] when a planned meal opens it and the recipe states
     * servings (spec meal-plan, "Opening a meal's recipe"). A view opened from outside the app has an [attempt] of its
     * own, so that it shares no state with a view of the same recipe further down (design D1 of outside-link-guards);
     * a view opened by a tap keeps the empty default.
     */
    @Serializable
    data class RecipeDetail(val localId: Long, val servings: Int? = null, override val attempt: String = "") : Route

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
        override val attempt: String = "",
    ) : Route

    /**
     * The link import of [url]: it loads the page and reads its recipe (design D4 of recipe-from-link). The [attempt],
     * unique for each import, tells a link shared again apart from any earlier import, so that it starts afresh.
     */
    @Serializable
    data class LinkImport(val url: String, override val attempt: String = "") : Route

    /** The conflict view of the recipe with [localId]. */
    @Serializable
    data class Conflict(val localId: Long, override val attempt: String = "") : Route

    /**
     * Cooking mode for the recipe with [localId], starting with [servings] (the recipe's own when `null`) on the
     * overview, or on [step] (from 1) when a timer notification opens it (design D4 of cooking-mode). Cooking mode
     * opened from a notification has an [attempt] of its own, as the recipe view does (design D2 of
     * outside-link-guards); one opened by a tap keeps the empty default.
     */
    @Serializable
    data class Cooking(
        val localId: Long,
        val servings: Int? = null,
        val step: Int? = null,
        override val attempt: String = "",
    ) : Route

    /**
     * The week view of the meal plan, the root of the back stack in the plan area, on the week of the epoch day [day]
     * or the current week when it is `null` (design D9 of meal-plan).
     */
    @Serializable
    data class Plan(val day: Long? = null) : Route {
        override val attempt: String get() = ""
    }

    /**
     * The share screen of the task list or calendar of [kind] at [href], shown with its [name] (design D3 of
     * list-sharing); opened only for lists and calendars the account owns.
     */
    @Serializable
    data class Share(val href: String, val name: String?, val kind: ShareKind, override val attempt: String = "") :
        Route

    /** Choosing, creating and stopping the plan calendar (design D8 of meal-plan). */
    @Serializable
    data class PlanCalendars(override val attempt: String = "") : Route

    /** The conflict view of the meal with [localId] (spec meal-plan, "Conflicts on meals"). */
    @Serializable
    data class MealConflict(val localId: Long, override val attempt: String = "") : Route

    /** The slot times of the plan calendar (spec meal-plan, "Changing the slot times"). */
    @Serializable
    data class SlotTimes(override val attempt: String = "") : Route

    /** The household area with its rooms, the root of the back stack there (design D12 of household-chores). */
    @Serializable
    data class Household(override val attempt: String = "") : Route

    /** Choosing, creating and stopping the chore list (spec household-chores, "Choosing the chore list"). */
    @Serializable
    data class ChoreLists(override val attempt: String = "") : Route

    /** How the chores of the last 28 days were shared (spec household-chores, "Fairness view"). */
    @Serializable
    data class Fairness(override val attempt: String = "") : Route

    /** The account screen with logout. */
    @Serializable
    data class Account(override val attempt: String = "") : Route

    /** The login for new credentials after the server rejected the stored ones. */
    @Serializable
    data class SignInAgain(override val attempt: String = "") : Route
}

/**
 * A new attempt, unique so that the key of a screen equals no other on the back stack, whether a link from outside or a
 * tap opens it.
 */
internal fun newAttempt(): String = UUID.randomUUID().toString()

/**
 * A copy of this route with a new attempt, so that its key equals no other on the back stack (design D1 of
 * no-equal-keys). The roots of the recipes, plan and shopping areas are never opened twice and come back as they
 * are; the household area can be, by a scanned tag (design D1 of tag-scan-keeps-screens).
 */
@Suppress("CyclomaticComplexMethod") // One branch per route type; exhaustive, so that a new route needs its own copy.
internal fun Route.again(): Route {
    val attempt = newAttempt()
    return when (this) {
        // No tap opens an area root; should one ever ask for it, it opens as before rather than crash.
        Route.RecipeList, Route.ShoppingList, is Route.Plan -> this

        is Route.Household -> copy(attempt = attempt)

        is Route.ManageLists -> copy(attempt = attempt)

        is Route.Categories -> copy(attempt = attempt)

        is Route.TaskConflict -> copy(attempt = attempt)

        is Route.RecipeDetail -> copy(attempt = attempt)

        is Route.RecipeEditor -> copy(attempt = attempt)

        is Route.LinkImport -> copy(attempt = attempt)

        is Route.Conflict -> copy(attempt = attempt)

        is Route.Cooking -> copy(attempt = attempt)

        is Route.Share -> copy(attempt = attempt)

        is Route.PlanCalendars -> copy(attempt = attempt)

        is Route.MealConflict -> copy(attempt = attempt)

        is Route.SlotTimes -> copy(attempt = attempt)

        is Route.ChoreLists -> copy(attempt = attempt)

        is Route.Fairness -> copy(attempt = attempt)

        is Route.Account -> copy(attempt = attempt)

        is Route.SignInAgain -> copy(attempt = attempt)
    }
}
