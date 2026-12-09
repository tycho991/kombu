# Design

## Context

The account screen is the route `Route.Account`; the only way to it is an icon in the top bar of the recipe list. The other areas already have per-area actions at the top: the plan and the household area have an overflow menu, the shopping list has a title menu that ends with "Manage lists", and the recipe list has a sort icon with its own dropdown. See proposal.md for the motivation.

## Goals / Non-Goals

**Goals:**
- One overflow menu per area with the same look and the same last entry, so that "Settings" is found in the same place everywhere.
- Fewer symbols in the top bars: sort and the account icon of the recipe list go into the menu.

**Non-Goals:**
- No new settings and no central place for per-area settings (plan calendar, slot times, chore list, categories); they stay in their area's menu.
- No change to the screen's content beyond its title and the new heading of the account section.

## Decisions

### D1 One shared overflow-menu composable

A small composable, for example `AreaMenu(entries, onSettings)`, draws the three-dot button and the dropdown and always appends a divider and "Settings" as the last entry. Each area passes its own entries in order. The plan and household menus are rebuilt on it instead of keeping their own `DropdownMenu`.

- Alternative: add "Settings" to each existing menu by hand. Rejected: four copies drift apart, and the rule "Settings is last" would not be enforced anywhere.

### D2 Menu contents per area

```
 Recipes    Sort by name (o) | Sort by last change (o) | --- | Settings
 Plan       Choose plan calendar | Slot times (if chosen) | --- | Settings
 Shopping   Manage lists | --- | Settings
 Household  Choose chore list | --- | Settings
```

The sort entries keep their radio marks (spec recipe-browsing, "Sort order"). The menu is shown in every state of the area, also before a list or calendar is chosen, so that "Settings" is never out of reach. The status light and the fairness icon stay where they are; the menu sits at the right end of the top bar.

### D3 Settings entry callback through the entries

Each area's `*Entry` in `KombuApp.kt` passes `onOpenSettings = { backStack.add(Route.Account) }` to its screen, as `RecipeListEntry` does today. The route keeps its name `Route.Account` to keep the change in the UI layer; renaming it to `Route.Settings` is a mechanical follow-up and may be done in the same task if it stays small.

### D4 Wording

New strings: `settings_title` ("Settings" / "Einstellungen"), used for the menu entry and the screen title, and `settings_account` ("Account" / "Konto") for the heading of the account section. The old `account_title` is removed once unused. The menu button reuses one content description ("More options" / "Weitere Optionen") for all areas; the existing `plan_menu` and `household_menu` strings are merged into it.

### D5 Shopping title menu

The title menu keeps the list switch and drops "Manage lists" and its divider. The empty-state button "Manage lists" (spec shopping-list, "Switching lists") stays, because it is the first step for a new user.

## Risks / Trade-offs

- [Settings is one tap deeper than the old icon on the recipe list] → accepted by the user in exchange for calmer top bars; the menu is in the same place everywhere.
- [Sorting the recipes takes one more tap] → sorting is rare, and the chosen order is remembered.
- [Users who learned "Manage lists" in the title menu look there first] → the title still opens the switch menu, and "Manage lists" is in the menu next to it.

## Migration Plan

UI only; no stored data changes. Rollback is reverting the commits.

## Test Strategy

JVM tests with Robolectric and the Compose test rule, as the existing UI tests in `app/src/test`:
- the shared menu: entries in order, "Settings" last, a divider before it;
- per area: the menu exists in every state (also with no list or calendar chosen) and "Settings" opens the settings screen; back returns to the area;
- recipe list: no account icon, both sort orders in the menu with the chosen one marked, choosing one sorts the list;
- shopping list: the title menu offers only the chosen lists, the overflow menu offers "Manage lists";
- settings screen: title "Settings", section "Account" above "App".
Existing tests that open the account screen through the recipe-list icon are moved to the menu. Coverage stays above the thresholds because every new composable is exercised by these tests.
