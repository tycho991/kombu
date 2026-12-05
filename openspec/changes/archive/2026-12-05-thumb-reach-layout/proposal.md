# Proposal

## Why

On a phone, Kombu is used with one hand, often while holding a basket or a pan. Two of its fields sit at the top edge, out of thumb reach: the input field of the shopping list and the search of the recipe list. At the same time, the bottom navigation bar takes 80 dp, and a row of suggestion chips sits between the field and the items. The chips are ranked by when an item was last bought, not by how often.

In daily use after the move from another list app, the maintainer asked for these changes:
- a smaller bar;
- both fields at the bottom;
- instead of the chips, a list of suggestions that appears when the field is tapped: the most likely items while the field is empty, then the ones matching the typed letters;
- the same for the recipe search.

## What Changes

- **Short navigation bar:** "Recipes", "Plan" and "Shopping" move to Material 3's short navigation bar, about 64 dp instead of 80 dp. Each area keeps its icon with the name below it, and the open area stays marked.
- **Shopping field:**
  - The input field moves from the top, below the title, to the bottom of the screen, directly above the navigation bar. While the user types, it sits directly above the keyboard. The title with the list menu and the status light stays at the top.
  - Tapping the field shows a list of suggestions directly above it, one per row with its category symbol, instead of the chip row.
  - With an empty field, the list shows the most likely items: the items of the open list that were ticked off most often, a recent tick-off weighing more than an old one.
  - While the user types, the list shows the names that match the typed letters: the household's items first, by the same likelihood, then catalog items.
  - Tapping a suggestion adds it, as before.
- **Purchase history:**
  - To count how often an item was bought, Kombu keeps a purchase history on the device: every tick-off it sees, its own and those a sync downloads from other members, each counted once.
  - It starts with the last tick-off of every done item. It is not uploaded, it is removed with its list or at logout, and it forgets tick-offs older than a year.
- **Recipe search:**
  - The search field also moves to the bottom, directly above the navigation bar, and above the keyboard while the user types. The title, the filters and the sort order stay at the top; "New recipe" moves up and stays above the search field.
  - Tapping the search field shows suggested recipes directly above it. With an empty field, they are the most likely recipes: those planned in the meal plan and those cooked on this device, a near date weighing more. While the user types, they are the recipes whose name matches.
  - Tapping a suggestion opens the recipe. The list behind the suggestions keeps filtering as before.
- What stays:
  - Adding a name that equals a done item still opens that item again.
  - New items still get their category from the household's lists or the catalog.
  - The "Done" section still shows what was ticked off in the last 24 hours.

Out of scope:
- syncing the purchase history or the cooking history between devices, or storing them on the server;
- showing counts or statistics of purchases;
- suggesting items from other lists than the open one, or recipes from outside the local copy;
- the item details sheet, the recipe view, the editor, the cooking mode and the plan: their layout stays;
- a setting to choose between fields at the top and at the bottom;
- hiding the navigation bar while scrolling.

Fixed decisions and design rules this change relies on:
- offline-first: the suggestions, the purchase history and the cooking history work without network;
- R1: nothing Kombu writes to CalDAV changes; the histories stay on the device;
- R2: no change is lost silently. The histories only read what happens and never change items, meals or recipes;
- R4: nothing personal in the repository; tests use invented items and recipes;
- R5: no user-visible text in code. The recipe suggestions get a new label in English and German; the shopping suggestions keep theirs;
- R6: own identity. The layout follows Material 3's patterns, not another app's.

No new dependency: `ShortNavigationBar` is part of Material 3 1.4.0, which Kombu already uses, and it is not experimental there. No quality gate is loosened.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `shopping-list`:
  - "Areas of the app": the navigation bar is the short bar with icon and name.
  - "Adding items" is split in two. "Adding an item" keeps its behavior unchanged. The new "Input field at the bottom" places the field above the navigation bar and above the keyboard.
  - "Suggestions while typing" and "Recently bought" are replaced by four new requirements:
    - "Purchase history": what Kombu records and keeps;
    - "Most likely items": the list for the empty field;
    - "Matching suggestions": the list while typing;
    - "Suggestions above the field": where and how the list is shown.
  - "Choosing a suggestion" stays unchanged.
- `recipe-browsing`:
  - the new requirement "Search field at the bottom" places the search field and "New recipe";
  - the new requirement "Recipe suggestions" adds the likely and matching recipes, the cooking history on the device, and opening a recipe from a suggestion;
  - "Search" itself stays unchanged.

`nextcloud-account` needs no change: its logout already deletes "all local recipe, task and meal data", which includes both histories.

## Impact

- `data` (Room):
  - Two new tables:
    - `purchase` (list, name, time of the tick-off), filled by SQLite triggers on `tasks`, so that local edits and every sync path are covered;
    - `recipe_use` (recipe, time), filled when cooking mode starts.
  - Migration 5 → 6 creates both, seeds the purchases from the done items and exports `6.json`.
  - Logout and stopping to use a list delete their entries.
- `shopping-catalog` (pure Kotlin): `Suggestions.rank` takes a weight per name instead of the time of the last purchase.
- `app`:
  - `AreaBar` uses `ShortNavigationBar`;
  - a shared suggestion list composable;
  - `ShoppingListScreen` and `AddItemBar`: field and suggestions at the bottom;
  - `ShoppingListViewModel`: likelihood from the purchase history;
  - `RecipeListScreen` and its view model: search field and suggestions at the bottom, likelihood from meals and cooking;
  - the cooking mode records its start.
  - A new string for the recipe suggestions' label, in English and German.
- Tests: JVM tests for the ranking, the likelihood, the triggers and the migration; Robolectric tests for the bar, both fields and both suggestion lists. The suggestion tests that expect chips below the field are rewritten for the list above it.
- Device check on the Pixel: both fields within thumb reach and above the keyboard, both suggestion lists, the short bar.
- No server or sync protocol change.
