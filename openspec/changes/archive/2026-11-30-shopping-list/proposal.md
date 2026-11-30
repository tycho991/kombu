# Proposal

## Why

`task-sync` keeps the chosen CalDAV task lists on the device and syncs them, but there is no screen for them yet. This change adds the shopping list itself: choosing lists, adding, ticking off and editing items, and deciding conflicts. It is the third of the five planned changes of the phase and the first one the household can use instead of its old shopping-list app (D12). Suggestions and the catalog with aisle groups follow in the next change, and adding a recipe's ingredients after that.

Decided with the user for this change:

- **Bottom navigation** with "Recipes" and "Shopping", which later takes the meal plan and the chores. Kombu opens the area used last.
- **Grouped by category.** Open items are grouped by their category (`CATEGORIES`, for example a shelf like "Cold shelf"), alphabetically within a group, with items without category in one group at the end. The user can give an item a category; the catalog of the next change fills categories in by itself.
- **Completed items** appear in a "Done" section below the open ones, expanded at first and collapsible, limited to the last 24 hours; tapping one opens it again. Older ones stay on the server as the history for suggestions (O13).
- **Switching lists** through a menu in the title bar, with all chosen lists and "Manage lists". Kombu remembers the list opened last.

## What Changes

- **Navigation:** a bottom navigation bar with "Recipes" and "Shopping". The app opens the area used last; the first start opens the recipes. Inner screens, such as a recipe or the cooking mode, keep the full screen without the bar.
- **Managing lists:** a screen that lists the account's task lists from the server:
  - with their color, and whether they are shared or only readable;
  - to choose lists, create a new list and stop using one, with a confirmation that names the pending changes;
  - without network it says so and still shows the chosen lists.
- **The shopping list:**
  - the title menu switches between the chosen lists;
  - an input field adds items: the field stays ready for the next item, and a name already open in the list is not added twice;
  - a tap on the checkbox ticks an item off and moves it into "Done", and a tap there opens it again;
  - tapping an item opens its details: rename, set or clear the category (choosing from the categories in use or typing a new one), delete.
- **Empty and special states:** no list chosen yet, an empty list, a list that is only readable (no adding or ticking off), a list that is gone from the account (offer to stop using it), and items whose change was refused.
- **Conflicts:** an item in conflict is marked. Its conflict view shows both versions of the colliding fields and offers "Keep mine" or "Take the server's"; deletion conflicts likewise.
- **Sync status for the list:** the shopping list shows when it was last synced, the current problem and pending changes, and offers to sync now. Every edit triggers a sync shortly after, as for recipes.
- **Data layer:**
  - `TaskRepository` gains a flow of shopping items with their extracted fields, so the screen does not parse iCalendar text;
  - a small preferences store keeps the area and the list used last.

Out of scope:

- Suggestions while typing, the history view, the starter catalog and automatic aisle groups (next change, O13, O14).
- Adding a recipe's ingredients to a list (change five).
- Store detection and store order (D17, O20–O22), and quantities as a separate field: quantities stay part of the item name.
- Sharing lists from the app; sharing stays in Nextcloud.
- Voice input (D13: not required).

The change relies on the fixed decisions:

- shopping lists as shared CalDAV task lists (D3, D12);
- Kotlin and Jetpack Compose;
- no Google Play Services.

It also relies on these design rules:

- R1: an item is a VTODO with `SUMMARY` and `CATEGORIES`, so Nextcloud Tasks and Tasks.org show it;
- R2: conflicts are shown to the user and never resolved silently;
- R5: every text in English and German resources;
- R6: the screens follow Kombu's own design; the old shopping-list app is a functional reference only.

## Capabilities

### New Capabilities

- `shopping-list`: the screens for choosing task lists and for using a shopping list (adding, ticking off, editing, grouping by category, completed items, read-only and gone lists, conflicts and sync status).

### Modified Capabilities

- `recipe-browsing`: the recipe list is no longer always the start screen; Kombu opens the area used last, the recipes on the first start.

## Impact

- `app`:
  - the bottom navigation in `KombuApp`, and the routes for the shopping list, managing lists, item details and the item conflict;
  - view models and Compose screens for these;
  - string resources in `values/` and `values-de/`.
- `data`:
  - `ShoppingItem` and `TaskRepository.items(listId)`, read from the existing extracted columns;
  - `ShoppingPreferences` (DataStore) for the area and the list used last;
  - a list of the categories in use per list.
- `sync`: no change; edits call `SyncControl.afterLocalChange()`.
- Dependencies: none. The navigation bar is part of Material 3, which the app already uses.
- Quality gates stay as they are; `app` keeps its threshold of 70 % lines.
