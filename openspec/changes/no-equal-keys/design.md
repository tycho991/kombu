# Design

## Context

Every tap that opens a screen goes through `openFrom(from, route)` or `replaceFrom(from, route)` in `ui/navigation/BackStack.kt` (navigation-guards). Both check only that `from` is on top. Links from outside open their screens through `openRecipeFromOutside`, `openCookingFromOutside`, `openLinkImport` and `showHouseholdFromOutside`. Each of these keeps its keys unique, by an `attempt` of its own or by keeping the area unique (outside-link-guards, chores-by-tag).

Three facts make equal keys harmful:

- Navigation 3 keeps saved state and the view model per key.
- `NavBackStack.remove(key)` removes the first equal element. The screens that close themselves (`onDone`, `onClose`, `onFinished` in `KombuApp.kt`) use it.
- `closeFrom(key)` checks only the screen on top, so a back arrow is safe. The other close paths are not.

The routes that a tap opens are listed in the proposal. Seven of them are data objects. `report/ScreenKeys.kt` maps routes to screen keys for bug reports and matches the data objects by equality.

## Goals / Non-Goals

**Goals:**
- After any sequence of taps and links, the back stack holds no two equal keys.
- No caller of `openFrom` has to know about attempts.

**Non-Goals:**
- Showing the user that a screen is open twice. Back shows each screen in turn, as after links from outside.
- Cleaning up equal keys in a back stack that an earlier version saved and that is restored now.

## Decisions

### D1 Every route a tap opens carries an attempt

All routes that `openFrom` or `replaceFrom` can open get `val attempt: String = ""`. That is every route except the area roots and `LinkImport`, which has one already. The seven data objects become data classes with only that field. `Route` gets an internal extension `Route.again(): Route`. It copies the route with `attempt = newAttempt()`. A root comes back unchanged. No tap opens a root, and if one ever did, it would open as before instead of crashing the app (review of no-equal-keys).

*Alternatives:*
- **Wrap the key** in a `Tapped(route, attempt)` key. Rejected: every `entry<Route.X>` would have to unwrap it, and the screen keys of bug reports too.
- **Attempts only on routes with parameters**, and a tap on a data object already further down opens nothing. Rejected: the user taps "Settings" and nothing happens, with no hint why.
- **Bring the lower screen to the top, or close the screens above it.** Rejected in outside-link-guards for moving, and by R2 for closing: an editor above could hold edits.

### D2 `openFrom` and `replaceFrom` apply the rule

```kotlin
internal fun NavBackStack<NavKey>.openFrom(from: NavKey, route: Route) {
    if (lastOrNull() == from) add(unique(route))
}

private fun NavBackStack<NavKey>.unique(route: Route): Route = if (route in this) route.again() else route
```

`replaceFrom` adds `unique(route)` the same way. The check is "anywhere on the back stack", not "directly below". Two screens with the same key share state wherever they are. A tap that finds no equal key keeps the empty attempt, so normal navigation and its saved keys stay as they are today.

### D3 Closing stays by key

`remove(key)`, `closeFrom(key)` and the outside helpers stay unchanged. With unique keys, `remove(key)` closes exactly its own screen. The one exception is a finished sign-in, which closes every sign-in screen (D5). That covers the requirement "Closing a screen closes only that screen". A test checks it for the cooking mode and the editor.

*Alternative:* close by index, from the last occurrence. Not needed while keys are unique, and an entry does not know its index.

### D4 Screen keys by type

`ScreenKeys.screen()` matches the former data objects with `is Route.Account` and so on, as it already does for the routes with parameters. The mapping stays exhaustive, so a new route still needs its own key.

### D5 A finished sign-in closes every sign-in screen

A tap can now put a second "Sign in again" above an earlier one, for example from the household area that a tag opened. Both ask for the same login. When one finishes, `finishSignIn()` removes every `Route.SignInAgain`, so the earlier one does not ask again for a login that is already accepted. A screen of another kind stays. A login flow that was still running on the earlier screen ends as if the user had cancelled it: nothing is stored, and its unused token expires on the server.

## Risks / Trade-offs

- **[Back stacks saved by an earlier version]** → A data object is saved by its serial name with no fields. As a data class whose field has a default, it decodes to the empty attempt. `RouteSavingTest` gets a case for one of them (`Account`) that encodes it the old way, through a stand-in `@SerialName` object. A restored back stack that already held equal keys stays as it was; this change only keeps new ones from appearing.
- **[Two editors of one recipe]** → The lower editor keeps its form. The editor compares the recipe it opened with the stored one when it saves, so a field both editors changed shows the usual collision question (R2). No edit is lost silently.
- **[Two screens of the same list, such as two "Manage lists" screens]** → Both read the same repository. A change in one shows in the other, as with two devices.
- **[`again()` on a root]** → It returns the root unchanged, so such a tap would behave as before this change. The rule test opens every route a tap can open, so a route without its own branch fails on the JVM. `again()` carries a justified `@Suppress("CyclomaticComplexMethod")`: one branch per route, kept exhaustive on purpose.
- **[The link import is the exception]** → A tap that imports a link closes an earlier import of the same link, as a link shared again does (recipe-from-link, outside-link-guards). The spec says so.

Test strategy:
- JVM (`BackStackTest`):
  - `openFrom` with an equal key further down adds a key with a fresh attempt and leaves the rest in order.
  - `openFrom` with no equal key keeps the empty attempt.
  - `replaceFrom` follows the same rule.
  - A table-driven test runs every route a tap can open twice through the scenario from the spec: an equal one further down, then a tap from a screen opened from outside. It checks that all keys stay distinct.
  - `remove` of the upper of two cooking modes leaves the lower one.
- Robolectric:
  - `CookingLinkTest` or `LinkImportTest`: cook from a recipe view a link opened, above an earlier view and its cooking mode. Back walks through all of them, and the earlier cooking mode keeps its ticks.
  - A chore-tag test: settings from the household area a tag opened above the settings. Back walks through both.
  - An editor test: edit from a view a link opened above an editor with an unsaved name. Back reaches the first editor with its name.
- `RouteSavingTest`: a data object saved the old way restores.
- Existing navigation, share, household and plan tests show that taps without an equal key behave as before.
- Coverage: the helpers are small and fully covered, and the route changes are covered by existing UI tests, so the thresholds hold.
- Device: one quick check of the settings scenario with a room tag.

## Migration Plan

Code-only. The new field has a default, so saved back stacks keep restoring. Rollback is a revert.
