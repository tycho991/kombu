# Proposal

## Why

A screen keeps taking taps for a moment while it slides or fades out. The review of v0.2.0-dev.19 found that most ways from one screen to another still act on such taps. Examples: a double tap on a recipe opens it twice. A double tap on a back arrow closes two screens and can empty the back stack. A tap on the area that is being left opens its screen on top of the area just chosen. Back then leads somewhere the user never was. settings-menu fixed this only for the top bars and menus of the four areas (`openFromArea`). This change applies the same rule to every user tap that navigates.

## What Changes

- Opening a screen is guarded everywhere, not only from area top bars and menus. A tap opens another screen only while the screen it was made on is on top of the back stack. This covers:
  - from the recipe list: open a recipe, create a recipe, import a link;
  - from the plan: open a recipe, open a meal conflict;
  - from shopping: categories, task conflict;
  - from household: task conflict;
  - "Sign in again" in every area;
  - from the recipe view: edit, resolve, cook, choose a plan calendar.
- In-app back arrows and close buttons close only their own screen, and only while it is on top. A second tap no longer closes the screen below or empties the back stack. Screens that already close themselves by their own key (editor, cooking, recipe conflict, link import) keep doing so.
- Switching areas from inside a screen ("Open list" in the plan and the recipe view, "Show in plan" in the recipe view) happens only while that screen is on top.
- `openFromArea` of settings-menu becomes the general helper, with a matching helper for closing. The area menus keep their behavior.
- Out of scope:
  - links from outside the app (shared text, shared links, timer notifications);
  - the results of the link import, which replace the import screen without a tap;
  - the system back gesture, which Navigation 3 already applies only to the top screen;
  - the area bar, which stays on screen during a switch and already ignores a tap on the current area;
  - changes to the look of any screen.

## Capabilities

### New Capabilities
- `navigation`: how taps move between screens. Each tap acts on the screen it was made on, and back returns one step to where the user came from.

### Modified Capabilities
None. The rule for the area menus stays in `app-settings`, from settings-menu. The new capability states the general rule that this rule is one case of.

## Impact

- App module only, navigation wiring:
  - `KombuApp.kt` (signed-in screens, recipe list, recipe view, conflict entries);
  - `PlanEntries.kt`, `ShoppingEntries.kt`, `HouseholdEntries.kt`, `LinkImportEntry.kt`;
  - the new `ui/navigation/BackStack.kt`;
  - the `back` lambda shared by the sub-screens.
- Screen composables keep their callbacks; only the lambdas passed in change. No data, sync or client changes, no new strings.
- No new dependency.
- Relies on R2 in spirit: a double tap must not silently leave a screen the user did not mean to leave, e.g. an unsaved choice in a sub-screen.
- Should be applied after settings-menu is archived, because it renames that change's `openFromArea`.
