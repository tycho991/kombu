# Design

## Context

The signed-in screens live on one Navigation 3 back stack (`NavBackStack<NavKey>` in `KombuApp.kt`). Each entry composable receives the back stack or a shared `back` lambda (`backStack.removeLastOrNull()`) and passes plain lambdas to its screen. During a transition NavDisplay keeps the outgoing entry composed and touchable. So every lambda can run while its screen is no longer on top (see proposal.md, Why).

settings-menu added `NavBackStack.openFromArea(from, route)`. It adds `route` only while `from` is the top entry, and is used for the top bars and menus of the four areas. Some closers are already safe because they remove their own key (`backStack.remove(key)`): the recipe editor, cooking mode, the recipe conflict on done, the link import, and the recipe view when its recipe is gone. Everything else uses `add`, `removeLastOrNull` or `showArea` unguarded:

- `KombuApp.kt`: RecipeListEntry (open recipe, create, sign in again, link import), RecipeDetailEntry (back, edit, resolve, cook, open list, show plan, choose plan calendar), ConflictEntry (back), and the shared `back` for PlanCalendars, MealConflict, SlotTimes, ManageLists, Categories, TaskConflict, ChoreLists, Fairness and Account.
- `PlanEntries.kt`: open conflict, open recipe, sign in again, open list.
- `ShoppingEntries.kt`: categories, open conflict, sign in again.
- `HouseholdEntries.kt`: open conflict, sign in again.

## Goals / Non-Goals

**Goals:**
- One small set of back-stack helpers that every tap-driven navigation goes through.
- Each entry names its own key once. Wrong wiring then shows up as "nothing happens" in the existing UI tests, not as a silent double push.

**Non-Goals:**
- Debouncing taps by time. The rule is about which screen is on top, not about how fast the user taps.
- Changing NavDisplay's transitions or the system back handling.
- Guarding programmatic navigation: links from outside, link-import results, and closing a recipe view whose recipe is gone.

## Decisions

### D1 Three helpers on the back stack, in `ui/navigation/BackStack.kt`

- `openFrom(from: NavKey, route: NavKey)` adds `route` only if `lastOrNull() == from`. It replaces `openFromArea`; the area call sites only change the name.
- `closeFrom(key: NavKey)` removes the top entry only if it equals `key` and is not the only entry.
- `showAreaFrom(from: NavKey, target, scope, preferences, root)` calls the existing `showArea` only if `lastOrNull() == from`. The area bar keeps calling `showArea` directly, because it is not part of a fading screen. Both take the `ShoppingPreferences` that store the area used last, not all of `KombuDependencies`. So the helpers have no dependency on the `ui` package and can be tested on the JVM.

All three move next to `Route` in `ui/navigation`, out of `KombuApp.kt`. `showArea` and `openLinkImport` move there too, so that the navigation rules live in one file. `openLinkImport(url)` gets a `from` parameter for the tap from the recipe list. App links keep calling it without one, through an overload or a nullable `from`; settled in the code, not visible outside.

*Alternative:* a time-based debounce in each screen's click handlers. Rejected: it does not cover a tap on the area that is being left, it needs changes in every screen, and a fixed delay is either too short on slow devices or noticeable on fast ones.

*Alternative:* a custom NavDisplay that blocks input during transitions. Rejected: it would fight the library, and it would also block taps the user means, such as a quick tap on the incoming screen.

### D2 Every entry passes its own key

`entry<T> { key -> … }` gives each entry its key. Data-object routes can use the constant (`Route.ShoppingList`). Data-class routes must use the `key` they receive, as `PlanEntry` already does: two recipe views of different recipes are different keys. The shared `back` lambda goes away. Each sub-screen entry gets `{ backStack.closeFrom(key) }`, and the entry functions that took `back: () -> Unit` keep that parameter. "Sign in again" is the exception: it calls its callback only once, when the sign-in has finished. That event fires only once, so the entry closes by `remove(key)` as the editor does, not by `closeFrom`, which would lose it while another screen is on top. The recipe conflict already closes on done by `remove(key)`. The other sub-screens that close themselves when done (meal and task conflicts resolved, calendar or list chosen, slot times saved) share their callback with the back arrow and keep `closeFrom`. Their done state lives in their view model, so they close as soon as they are on top again.

### D3 Equality decides "on top"

Route keys are data objects or data classes, so `==` compares values. A recipe view of recipe 3 equals another recipe view of recipe 3 with the same servings. That is the same screen for this rule, which is what we want. The plan's key keeps its `day` for as long as the entry lives, so the plan compares against its own key.

### D4 NavDisplay's own back stays as it is

`NavDisplay(onBack = …)` handles the system back gesture, which always means the top entry. It keeps `removeLastOrNull()`; how it behaves on the root entry does not change. Only in-app arrows and close buttons use `closeFrom`.

## Risks / Trade-offs

- **[Wrong key at a call site makes a button do nothing]** → The existing UI tests cover every route a user can open: recipe view, editor, cooking, conflicts, categories, lists, chore lists, fairness, settings, plan calendars, slot times, sign in again. A wrong key makes them fail. Task 3 runs them all.
- **[A screen that wants to open something while not on top]** → None exists today. Sheets and dialogs are not back-stack entries, so a screen with an open sheet is still on top. If one appears later, it calls `add` deliberately, with a comment.
- **[Same-frame races are not reproducible in Robolectric]** (lesson from item-details-redesign) → The helpers' rules are tested on the JVM with plain back stacks. The UI tests cover double taps on one screen; with animations off in tests, those land after the first tap's state change. The cross-screen fade cases are checked on a device.

Test strategy:
- JVM unit tests for the three helpers. Cases: own key on top, another key on top, the same key twice, the only entry, a plan with a day.
- Robolectric UI tests for a double tap on a recipe and on a sub-screen's back arrow.
- The existing navigation tests show the wiring still works.
- A device check of the transition taps.

Nothing talks to the server, so there is no offline behavior to describe. Coverage stays above the thresholds: the helpers are fully covered and the wiring is covered by the UI tests.

## Migration Plan

Code-only, no data. Rollback is a revert of the commit.
