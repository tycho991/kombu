package io.github.tycho991.kombu.bugreport

/**
 * A part of Kombu that a report or an error belongs to.
 *
 * @property key the stable English name a report shows.
 * @property syncs whether the area syncs, and so has a row in the app state's sync lines.
 */
public enum class Area(public val key: String, public val syncs: Boolean) {
    /** Recipes, synced with Cookbook. */
    RECIPES("recipes", syncs = true),

    /** The shopping lists. */
    SHOPPING("shopping", syncs = true),

    /** The meal plan. */
    PLAN("plan", syncs = true),

    /** The household chores. */
    HOUSEHOLD("household", syncs = true),

    /** The Nextcloud account: the login, signing in again and the account screen. */
    ACCOUNT("account", syncs = false),

    /** App updates. */
    UPDATES("updates", syncs = false),

    /** Kombu as a whole, such as its start. */
    APP("app", syncs = false),
}

/**
 * A screen of Kombu (design D6 of in-app-bug-reporter): one for each type of route and each step of the login, never
 * with what the route carries.
 *
 * @property key the stable English name a report shows.
 * @property area the area the screen belongs to.
 */
public enum class Screen(public val key: String, public val area: Area) {
    /** The start, before Kombu knows whether an account is signed in. */
    STARTING("start", Area.APP),

    /** The login: entering the server address. */
    LOGIN_ADDRESS("login: address", Area.ACCOUNT),

    /** The login: checking the server. */
    LOGIN_CHECKING("login: checking server", Area.ACCOUNT),

    /** The login: waiting for the approval in the browser. */
    LOGIN_WAITING("login: waiting for approval", Area.ACCOUNT),

    /** Signing in again after the server rejected the stored credentials. */
    SIGN_IN_AGAIN("sign in again", Area.ACCOUNT),

    /** The account screen. */
    ACCOUNT("account", Area.ACCOUNT),

    /** The recipe list. */
    RECIPE_LIST("recipe list", Area.RECIPES),

    /** The view of one recipe. */
    RECIPE_DETAIL("recipe", Area.RECIPES),

    /** The recipe editor. */
    RECIPE_EDITOR("recipe editor", Area.RECIPES),

    /** The import of a recipe from a link. */
    LINK_IMPORT("link import", Area.RECIPES),

    /** The conflict view of a recipe. */
    RECIPE_CONFLICT("recipe conflict", Area.RECIPES),

    /** Cooking mode. */
    COOKING("cooking mode", Area.RECIPES),

    /** The shopping list. */
    SHOPPING_LIST("shopping list", Area.SHOPPING),

    /** Managing the shopping lists. */
    MANAGE_LISTS("manage lists", Area.SHOPPING),

    /** The categories of a shopping list. */
    CATEGORIES("categories", Area.SHOPPING),

    /** The conflict view of a shopping item. */
    ITEM_CONFLICT("item conflict", Area.SHOPPING),

    /** Sharing a shopping list. */
    SHARE_SHOPPING_LIST("share shopping list", Area.SHOPPING),

    /** The week of the meal plan. */
    PLAN("meal plan", Area.PLAN),

    /** Choosing the plan calendar. */
    PLAN_CALENDARS("plan calendars", Area.PLAN),

    /** The conflict view of a meal. */
    MEAL_CONFLICT("meal conflict", Area.PLAN),

    /** The slot times of the plan calendar. */
    SLOT_TIMES("slot times", Area.PLAN),

    /** Sharing the plan calendar. */
    SHARE_PLAN_CALENDAR("share plan calendar", Area.PLAN),

    /** The rooms of the household. */
    HOUSEHOLD("household", Area.HOUSEHOLD),

    /** Choosing the chore list. */
    CHORE_LISTS("chore lists", Area.HOUSEHOLD),

    /** The fairness view. */
    FAIRNESS("fairness", Area.HOUSEHOLD),

    /** Sharing the chore list. */
    SHARE_CHORE_LIST("share chore list", Area.HOUSEHOLD),
}

/**
 * The release channel of the build.
 *
 * @property key the English name a report shows.
 */
public enum class Channel(public val key: String) {
    /** Stable releases. */
    STABLE("stable"),

    /** Dev releases. */
    DEV("dev"),
}

/**
 * The type of the build.
 *
 * @property key the English name a report shows.
 */
public enum class BuildType(public val key: String) {
    /** A release build. */
    RELEASE("release"),

    /** A debug build. */
    DEBUG("debug"),
}

/**
 * How the last sync of an area ended.
 *
 * @property key the English name a report shows.
 */
public enum class SyncOutcome(public val key: String) {
    /** The sync ended without a problem. */
    OK("ok"),

    /** The server could not be reached. */
    OFFLINE("offline"),

    /** The server answered with an error. */
    SERVER_ERROR("server error"),

    /** The server rejected the stored credentials. */
    CREDENTIALS_REJECTED("credentials rejected"),

    /** The Cookbook app is missing on the server. */
    COOKBOOK_MISSING("cookbook missing"),

    /** The Cookbook app on the server is too old. */
    COOKBOOK_TOO_OLD("cookbook too old"),

    /** The area is set up, but no sync of it has ended since Kombu started. */
    NOT_RUN("not run yet"),

    /** The area is not set up, such as no chore list chosen. */
    NOT_USED("not used"),
}

/**
 * The sync of one area for the app state.
 *
 * @property area the area.
 * @property outcome how its last sync ended.
 * @property at when its last sync ended, in epoch milliseconds, if known.
 * @property status the HTTP status of a server error.
 * @property pending the number of changes not yet uploaded.
 * @property conflicts the number of conflicts waiting.
 */
public data class AreaSync(
    val area: Area,
    val outcome: SyncOutcome,
    val at: Long? = null,
    val status: Int? = null,
    val pending: Int = 0,
    val conflicts: Int = 0,
)

/**
 * What a report may say about the app (spec bug-reporting, "Contents of the app state", design D6). It holds only
 * enums, numbers and strings from the system, so that no name from the household's data, the account or the server
 * fits: there is no field for one.
 *
 * @property version the app's version name, such as `0.2.0-dev.12`.
 * @property channel the release channel.
 * @property buildType the type of the build.
 * @property androidRelease Android's release, such as `15`.
 * @property apiLevel Android's API level.
 * @property manufacturer the device's manufacturer as the system names it.
 * @property model the device's model as the system names it.
 * @property language the app language as a BCP 47 tag, such as `de-DE`.
 * @property screen the screen the report was started on; its area is the report's area.
 * @property signedIn whether a Nextcloud account is signed in.
 * @property syncs the sync of each area that syncs, in the order of [Area].
 */
public data class AppState(
    val version: String,
    val channel: Channel,
    val buildType: BuildType,
    val androidRelease: String,
    val apiLevel: Int,
    val manufacturer: String,
    val model: String,
    val language: String,
    val screen: Screen,
    val signedIn: Boolean,
    val syncs: List<AreaSync>,
)
