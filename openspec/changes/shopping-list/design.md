# Design

## Context

See proposal.md for why. The state this design builds on:

- **`data`:**
  - `TaskListRepository` offers `lists()`, `availableLists()`, `choose`, `createList`, `stopUsing(listId, confirmed)` and `status()`;
  - `TaskRepository` offers `tasks(listId)`, `create`, `change(localId, TaskEdit)`, `delete`, `resolve(seen, Resolution)`, `unsyncedCount` and `clearAll`;
  - the `tasks` table already holds extracted columns: `summary`, `categories` (newline-joined), `completed`, `completedAt` and `readable`;
  - `BrowsePreferences` shows the DataStore pattern for small settings.
- **`app`:**
  - `KombuApp` uses Navigation 3 with one back stack, which starts at `Route.RecipeList`; `MainViewModel` decides between login and start;
  - `KombuDependencies` carries the repositories into the screens, and tests build it with an in-memory database and fakes;
  - the recipe list has a `SyncStatusBar` and maps `SyncProblem` to string resources;
  - recipe conflicts have their own screen.
- **Sync:** every task edit raises the change counter, and `SyncControl.afterLocalChange()` schedules the sync.

## Goals / Non-Goals

**Goals:**

- The shopping list works fully offline and reacts at once; the network only matters for managing lists.
- The screen never parses iCalendar text on the main thread: it reads extracted fields.
- Every user-visible text is a resource in English and German, and every scenario of the spec has a Robolectric test.

**Non-Goals:**

- Suggestions, the catalog and store order (later changes).
- Tablet or two-pane layouts; the bar and the screens work on any width, but the layout is the phone layout.
- Reordering items by hand.

## Decisions

### D1 Navigation

`KombuApp` gets two top-level routes, `Route.RecipeList` and `Route.ShoppingList`. A Material 3 `NavigationBar` is shown only while the top of the back stack is one of them, so inner screens keep the full height (spec "Areas of the app").

Selecting an area replaces the back stack with that area's root route. Selecting the current area again does nothing. This keeps one back stack, as Navigation 3 is used today, and the system back from an area root leaves the app as before.

`ShoppingPreferences` in `data` (DataStore file `shopping`) stores:

- `lastArea`: `RECIPES` or `SHOPPING`;
- `lastListId`: the list opened last.

`MainViewModel` reads `lastArea` before it reports `SignedIn`, so the first frame already shows the right area and nothing flickers. App links, such as a timer or a shared recipe, still open their own route on top of the recipe root.

Alternative considered: one back stack per area, kept when switching. It needs a custom saver for several stacks and gives little for two shallow areas. Rejected for now; the meal plan can bring it if needed.

### D2 Shopping items for the screen

`TaskRepository.items(listId): Flow<List<ShoppingItem>>` maps the rows of `TaskViewDao.visible` without parsing:

- `localId`, `summary`, `categories` (split from the column), `completed`, `completedAt`;
- `state`, `conflict` and `uploadError`, from which the screen derives the markers.

Unreadable and locally deleted rows are left out by the query as before.

Grouping and filtering happen in `ShoppingListViewModel`, from the flow:

- **Open items** are grouped by their first category. Groups and items are sorted with a `java.text.Collator` for the app locale, at primary strength, so case and accents do not split items. The group without category comes last. When items write a category differently, such as `Kühlregal` and `kühlregal`, the group shows the most frequent spelling, and on a tie the spelling of the item created first.
- **Done items** are those with `completed` and `completedAt` within the last 24 hours of an injected clock, latest first. Items completed by another app without a `COMPLETED` time have no `completedAt` and count as older.
- **Categories in use** for the details are the distinct first and further categories of all items of the list, in the same order.

### D3 Adding, ticking off, editing

- **Adding:** the input field at the bottom of the list, above the navigation bar, follows the keyboard (`imePadding`). The view model trims the text. An empty text adds nothing. If an open item has the same name, compared at the collator's primary strength, it is not added; the screen scrolls to that item and highlights it briefly. Otherwise it calls `TaskRepository.create(listId, name)`. The field keeps focus and is cleared.
- **Ticking off:** `change(localId, TaskEdit.Complete)` or `TaskEdit.Reopen`. The flow moves the item; nothing waits for the network.
- **Details:** a modal bottom sheet with the name field, a category field with a drop-down of the categories in use (typing a new one is allowed), and "Delete". The changes are saved when the sheet closes:
  - a changed name → `TaskEdit.Rename`;
  - a changed category → `TaskEdit.SetCategories`, with the category as the only one, or none.

  A "Done" button saves and closes the sheet; closing it by swiping saves as well.

  Setting a category replaces the item's categories. That is the user's explicit edit, so other apps' extra categories on that item may go.
- **Delete with undo:** the view model hides the item at once and shows a snackbar with "Undo". Only when the snackbar ends without "Undo" does it call `TaskRepository.delete`. If the app dies in those seconds, the item stays; nothing is lost, only the deletion.

After every stored change the view model calls `SyncControl.afterLocalChange()`.

Alternative considered for undo: delete at once and restore the previous row on undo. It needs a new restore call in the repository, which has to put back state, base and ETag exactly. The delayed delete needs nothing new.

### D4 Managing lists

`ManageListsViewModel` loads `availableLists()` when the screen opens and on pull-to-refresh, and combines the result with `lists()`:

- every list of the account with a checkbox, its color dot, "Shared by another account" when it is not in the account's own home, and "Read only" when not writable;
- chosen lists that the server did not report, marked as gone;
- offline: a notice, and the chosen lists only.

"New list" opens a dialog for the name and calls `createList`. Unticking a chosen list calls `stopUsing(listId)`; `NeedsConfirmation(count)` opens a dialog with the count as a plural resource, and confirming calls `stopUsing(listId, confirmed = true)`.

Whether a list is shared is read from its address: a chosen list whose `href` is not below the account's calendar home is shared. Nextcloud puts shares into the sharee's home with an `_shared_by_` suffix, so the client marks a list as shared when its last path segment contains `_shared_by_`. This is a display hint only, so a wrong guess has no effect on data.

### D5 Read-only, gone and refused

From `TaskListRepository.status()`, per list:

- `writable == false`: a notice "This list can only be read". The input field and the checkboxes are disabled, and the details open read-only.
- `state == GONE`: a notice with "Stop using".
- `uploadError == READ_ONLY` on an item: a small "Not uploaded" marker with an explanation in the details.

### D6 Conflicts

An item with `state == CONFLICT` shows a conflict marker and opens `Route.TaskConflict(localId)` instead of the details. `TaskConflictViewModel` reads the `LocalTask` and parses `local`, `base` and `server` with `VTodo` once, off the main thread, to show three fields for each side: name, category and done. For deletion conflicts it shows the remaining version and says which side deleted it.

"Keep mine" and "Take the server's" call `TaskRepository.resolve(seen, …)`. A conflict "deleted on the server" whose item came back on the server meanwhile is shown and resolved as both-changed, so "Keep mine" becomes a change on top of the server version (found while testing; `TaskRepository.resolve` follows the same rule). A `false` result (the server version moved meanwhile) reloads the view with the new version and says so, as the recipe conflict screen does.

### D7 Sync status in the shopping list

A compact status line below the title:

- "Synced 10:42", or the problem from the existing `SyncProblem` string resources;
- the pending count and the conflict count of the open list, from `ListStatus`;
- a "Sync now" action that calls `SyncControl.syncNow()`;
- a spinner while `SyncControl.running` is true.

The recipe `SyncStatusBar` stays as it is, because its texts are about recipes.

### D8 Dependencies and wiring

`KombuDependencies` gains:

- `tasks: TaskRepository`;
- `taskLists: TaskListRepository`;
- `shopping: ShoppingPreferences`;
- `clock: () -> Long`, for the 24-hour window in tests.

`AppContainer` already creates the repositories, and it adds the preferences with the DataStore file `shopping`. No new library is needed: `NavigationBar`, `ModalBottomSheet`, `ExposedDropdownMenuBox` and the snackbar are part of Material 3.

The DataStore file `shopping` is excluded from backups like the other app data. It only holds two ids, but the list id is meaningless on another device.

## Offline behaviour and failure modes

- Everything on the shopping list works offline and is stored at once. Edits become pending changes, and the status line shows them with the offline problem.
- "Manage lists" needs the network to load the account's lists and to create one. Offline it says so and still shows the chosen lists, which can be stopped.
- A list created while the network drops mid-request: `createList` fails and nothing is chosen; the user can retry. If the server created it anyway, it shows up in the next load of "Manage lists".
- A conflict resolved against a server version that moved meanwhile is refused by the repository; the view reloads and shows the new version (D6).
- Deleting with undo loses only the deletion if the app dies within the undo time (D3).

## Test strategy

- **`data` (Robolectric, 80 % / 70 %):**
  - `TaskRepository.items` maps every state, the categories and `completedAt` from the columns;
  - `ShoppingPreferences` keeps the area and the list, and falls back to recipes and to no list for unreadable files.
- **`app` (Robolectric with Compose, 70 % lines), one test per spec scenario:**
  - the navigation bar and the start area, and the bar hidden on inner screens;
  - managing lists, online and offline, including create and stop with confirmation, against a fake `TaskListsApi`;
  - switching lists and the remembered list; groups and their order with German names; adding, duplicates and ticking off;
  - the 24-hour "Done" section with an injected clock; details with rename, category and delete with undo;
  - read-only, gone and refused states; both conflict kinds; the status line;
  - every screen in English and German (`@Config(qualifiers = "de")`), with all texts from resources.
- **Emulator (manual):** the debug APK on the Android 16 emulator against a throwaway Nextcloud 31, run in Docker behind HTTPS with a self-made certificate. Only a temporary network rule that is not checked in lets the debug build trust it; the rule, the certificate and the container are removed afterwards. The check covers:
  - choosing a shared list, adding and ticking off offline (flight mode) and syncing afterwards;
  - a change by the second account arriving;
  - a conflict decided in the conflict view;
  - the items readable in the Nextcloud Tasks web app.
- **Phone (by the user, before replacing the old app):** a week of real shopping with the household. It is recorded as a deferred task like the device tests of v1.

## Risks / Trade-offs

- [Grouping by the first category only] → An item from another app with several categories shows in the first one. Kombu's own items have one category. The catalog change can refine this.
- [Two people add the same item at the same time] → Both are created, because each device only checks its own copy. The second shows as a duplicate after the next sync, and the user can delete it. The suggestions change may merge duplicates.
- [The 24-hour window hides items ticked off yesterday morning] → It matches a typical shopping trip. The history view of the suggestions change shows older ones.
- [The `_shared_by_` hint is Nextcloud-specific] → It only affects a label. Other servers show no "shared" label, which is acceptable.
- [Replacing the back stack on area switch loses the recipe the user had open] → The recipe list keeps its search and sort, as today. Kept stacks can come later (D1).
