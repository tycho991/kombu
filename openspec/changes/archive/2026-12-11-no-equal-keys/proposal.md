# Proposal

## Why

outside-link-guards keeps links from outside the app from putting two equal keys on the back stack. A tap made on a screen that such a link opened can still do it. Two examples:

- A shared link leads to the recipe view of a recipe whose view and cooking mode are already open further down. A tap on "Cook" there builds `Cooking(id, servings)`, which equals the cooking mode below.
- A room tag opens the household area above the open settings. A tap on "Settings" there builds `Account`, which equals the screen below.

Equal keys share their saved state and view model in Navigation 3. `backStack.remove(key)` removes the first equal key, so closing the upper screen closes the lower one and leaves the upper one in place. The maintainer accepted this gap for dev.21 and asked for a general rule (review of outside-link-guards, 2026-12-11).

## What Changes

- A tap never puts a key on the back stack that is already there. When the screen it asks for is already open further down, the tap opens a screen of its own, with an `attempt` of its own, as a link from outside does. Nothing further down moves or closes.
- Every route that a tap can open gets an `attempt` field with an empty default, as `RecipeDetail`, `RecipeEditor`, `Cooking` and `LinkImport` already have:
  - The data objects `ManageLists`, `PlanCalendars`, `SlotTimes`, `ChoreLists`, `Fairness`, `Account` and `SignInAgain` become data classes.
  - `Categories`, `TaskConflict`, `Conflict`, `MealConflict` and `Share` get the field too.
  - The area roots `RecipeList`, `ShoppingList`, `Plan` and `Household` stay as they are. A tap never opens them; switching areas replaces the whole back stack, and `showHouseholdFromOutside` already keeps the household area unique.
- `openFrom` and `replaceFrom` apply the rule to every tap. No caller has to change how it builds its route.
- A test states the invariant for all helpers in `BackStack.kt`: no sequence of taps and links leaves two equal keys on the back stack.

Out of scope:
- Reusing the screen further down, by moving it up or by closing the screens above it. Moving was rejected in outside-link-guards, because it leaves cooking modes and editors out of order. Closing could drop an editor with edits (R2).
- Which of two cooking modes of one recipe a notification reuses. This stays a non-goal, as in outside-link-guards.
- Changes to how links from outside open their screens.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `navigation`: a new requirement says that a tap never opens a screen whose key is already on the back stack. Instead it opens a screen of its own and leaves the screens below in place.

## Impact

- `app/.../ui/navigation/Route.kt`: an `attempt` on every route a tap opens. Seven data objects become data classes.
- `app/.../ui/navigation/BackStack.kt`: `openFrom` and `replaceFrom` give a new attempt when the key is already on the back stack. A helper `Route.again()` copies a route with a new attempt.
- Callers that name these routes change from `Route.Account` to `Route.Account()`, and so on, in `KombuApp.kt`, `HouseholdEntries.kt`, `ShoppingEntries.kt`, `PlanEntries.kt` and `report/ScreenKeys.kt` (`is` checks instead of equality), and in their tests.
- Saved back stacks: a data object saved by an earlier version must restore as the data class with an empty attempt. `RouteSavingTest` covers this.
- Design rules: R2 (no edit is lost, so nothing further down closes). No new dependency, and no quality gate changes.
