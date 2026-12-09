# Design

## Context

See proposal.md for the motivation. The current state:

- **Layout:**
  - `KombuApp` has the outer `Scaffold`. Its `bottomBar` is `AreaBar`, a Material 3 `NavigationBar` (80 dp plus the system navigation inset), and it sets `contentWindowInsets = WindowInsets(0)`. Each area screen gets `Modifier.padding(padding).consumeWindowInsets(padding)`.
  - `ShoppingListScreen` has its own `Scaffold`. Its `topBar` is `TopArea`: the title bar, then `AddItemBar` (field and chip row), per design D6 of shopping-list-layout. Its content column carries `imePadding()`.
  - `RecipeListScreen` has its own `Scaffold`. The content column starts with `SearchField`, then `FilterRow`, then the list, and the extended FAB "New recipe" sits at the bottom end.
- **Suggestions:**
  - `ShoppingListViewModel` keeps the field's text and focus (`input()`) and computes `ShoppingUiState.suggestions` with `suggestions()` from `NewItems.kt`.
  - `suggestions()` calls `Suggestions.rank` in the pure Kotlin module `shopping-catalog` with `PastItem(name, completedAt)`. It orders the household's names by the last tick-off.
  - `add(text, suggestion)` adds a chosen suggestion with the typed quantity.
- **Data:**
  - A task stores only its current state. `tasks.completedAt` is derived from the `COMPLETED` property of the shown ICS (`TaskMapping`), so a local tick-off and its echo from the server carry the same value.
  - A task that is bought again is the same VTODO, opened again and ticked off again; the earlier tick-off is overwritten.
  - Meals (`meal`) carry `recipeId` (the Cookbook id, which is `recipes.remoteId`) and `startAt`, for the synced period of −8/+26 weeks.
  - The database is at version 5.

## Goals / Non-Goals

**Goals:**
- Both fields sit at the bottom and follow the keyboard, through the inset handling Compose already gives.
- One suggestion list component serves both screens.
- The purchase history catches every tick-off Kombu stores, whichever code path stores it, and counts each once.
- The ranking is pure and tested on the JVM; the screens only feed it data.

**Non-Goals:**
- A general usage-tracking or analytics layer.
- Changing how tasks, meals or recipes are stored or synced.
- Hiding the bar while the keyboard is open or while scrolling.

## Decisions

### D1 `ShortNavigationBar` for the area bar

`AreaBar` switches from `NavigationBar`/`NavigationBarItem` to `ShortNavigationBar`/`ShortNavigationBarItem` of Material 3 1.4.0. Its default arrangement for compact widths puts the label below the icon, its container is 64 dp high, and it applies the navigation bar insets itself. Icons, labels, `selected` and `onClick` stay. `AreaBar` gets the test tag `AREA_BAR_TAG`.

Alternatives considered:
- `NavigationBar` with `Modifier.height(64.dp)`: it clips the indicator and the label.
- Icons without labels: rejected by the maintainer.

### D2 Field and suggestions in the screen's bottom bar

Both screens put a column into the `bottomBar` slot of their own `Scaffold`: first the suggestion list (D3), when shown, then the field. The column carries `Modifier.imePadding()`.

The insets work out like this:
- The outer padding (area bar plus navigation inset) is already consumed, so `imePadding()` adds only the part of the keyboard that rises above the area bar. The field ends up directly on top of the keyboard.
- The inner `Scaffold` measures its bottom bar including padding and suggestions. Its content padding therefore grows, and the items above stay scrollable to their end.
- The `imePadding()` on the shopping content column is removed; keeping it would count the keyboard twice.

Shopping:
- `TopArea` keeps only the title bar.
- `AddItemBar` keeps `AddItemField` and its focus tracking, and drops `SuggestionRow`.

Recipes:
- `SearchField` moves from the content into the bottom bar column, and `FilterRow` stays first in the content.
- The `Scaffold` places the FAB above its bottom bar by itself, so "New recipe" stays above field and suggestions.

Alternatives considered:
- Hiding the area bar while the keyboard is open: the keyboard covers it anyway on an edge-to-edge window, and hiding it makes the content jump twice per edit.
- The suggestions as a popup (`DropdownMenu` or `Popup`) anchored to the field: popups place themselves below the anchor first and fight the keyboard insets; a plain column in the bottom bar stays in the layout and gets the insets for free.

### D3 `SuggestionList`: one list for both screens

A new internal composable `SuggestionList(rows, label, onChoose)` in `app/ui` shows the rows of either screen:
- the list is a `LazyColumn` with `heightIn(max = …)`: at most four and a half rows high, so that a cut-off row shows that it scrolls;
- each row is a `ListItem` with a leading symbol and the name;
- the column has a `contentDescription` from `label`: the existing `shopping_suggestions`, or the new `recipes_suggestions` ("Suggested recipes" / "Vorgeschlagene Rezepte");
- the top edge has a divider, so the list reads as attached to the field.

The shopping rows:
- carry the `CategoryLook` of the category the item would get: from the household's lists first, then the catalog, the same lookup as `categoryFor` in `NewItems.kt`;
- with none, they carry the neutral symbol.

The recipe rows show the recipe symbol (`ic_restaurant`). The list renders nothing when `rows` is empty, so the field sits alone.

### D4 Purchase history: a table filled by triggers

New Room entity `purchase`:
- columns `listId` (FK to `task_lists`, `onDelete = CASCADE`), `name` (the summary as stored) and `boughtAt` (epoch milliseconds);
- a unique index on `(listId, name, boughtAt)`.

Two SQLite triggers on `tasks` fill it with an `INSERT … WHERE NOT EXISTS` on the same list, name and time. They do not use `INSERT OR IGNORE`, because the conflict clause of the outer statement overrides the trigger's, and Room writes `UPDATE OR ABORT`:
- `AFTER INSERT ON tasks WHEN NEW.completed = 1 AND NEW.completedAt IS NOT NULL`;
- `AFTER UPDATE OF completedAt, completed ON tasks WHEN NEW.completed = 1 AND NEW.completedAt IS NOT NULL AND (OLD.completedAt IS NULL OR OLD.completedAt != NEW.completedAt)`.

The triggers delete nothing. Each time the database opens, a `RoomDatabase.Callback.onOpen` deletes the purchases and cooking starts older than a year by the app's clock, so that a wrong date from another client cannot erase a history. The time comes from Kotlin, not from SQLite's `now`, so that tests with a fixed clock stay valid. A done item another client stored without `COMPLETED` has no row; the view model adds it with weight 0, so it is suggested after the others, as before this change.

Why triggers:
- tasks reach the table through several paths: local edits in `RoomTaskStore`, the pull, the push's settle and rebase, and conflict resolution;
- a trigger covers each of them now and every later one, without a call to forget.

How the requirements follow from it:
- **Counted once:** the unique index makes a local tick-off and its server echo one row, because both carry the same `completedAt` from the ICS.
- **First download:** the done items of a list inserted for the first time seed it through the insert trigger.
- **Bought again:** a new `completedAt` adds a row; reopening sets `completed = 0` and adds nothing.

Room does not manage triggers, so the triggers come from one place, `PurchaseTriggers.create(db)`, used in two spots:
- `MIGRATION_5_6`, which creates the table, the triggers, and seeds `INSERT OR IGNORE INTO purchase SELECT listId, summary, completedAt FROM tasks WHERE completed = 1 AND completedAt IS NOT NULL`;
- a `RoomDatabase.Callback.onCreate`, for new installs.

Logout deletes the task lists, so the cascade empties `purchase`; stopping to use a list does the same for that list. Names are compared ignoring case in Kotlin, with the app's collator, not in SQL, because SQLite's `lower()` only folds ASCII.

Alternatives considered:
- Recording in Kotlin at each write path: easy to miss one, such as a conflict resolution that ticks off.
- A counter column on `tasks`: a server download replaces the row's content, and a counter cannot tell an echo from a new purchase.

### D5 Cooking history: `recipe_use`

New Room entity `recipe_use`:
- columns `recipeId` (FK to `recipes.localId`, `onDelete = CASCADE`) and `usedAt`;
- an index on `recipeId`.

`CookingViewModel` records a start once per opened cooking mode, through `RecipeRepository.recordCooking(localId, at)`, not again on a configuration change. That call also deletes every start older than a year. The logout's recipe deletion takes the rows with it through the cascade. The table comes with `MIGRATION_5_6`, without a seed.

### D6 Likelihood

A pure function `likelihood(times: List<Long>, now: Long): Double` in `app/ui/Likelihood.kt` sums `0.5.pow(|now − t| / 30 days)` over the times. Using the absolute value makes upcoming meals count by their distance too, as the spec says ("before or after").

- **Shopping:** the view model groups the purchase rows of the open list by name, ignoring case. It shows a name in the spelling of its latest row and gets `weight` and `lastBoughtAt` for each.
- **Recipes:** the view model combines two sources:
  - the meals with a `recipeId`, mapped to local recipes by `remoteId`;
  - the `recipe_use` rows.

  Each recipe gets the likelihood of all their times together.

`shopping-catalog`'s `PastItem` becomes `PastItem(name, weight, lastBoughtAt)`, and `Suggestions.rank` orders the household's names by `weight`, then `lastBoughtAt`, both descending. Matching, catalog fill-up, de-duplication and the limit of eight stay as they are. With an empty query, it returns the household's names alone, as today. KDoc follows the new meaning.

Recipe matching lives in the recipe list's view model, as a small pure helper `recipeSuggestions(query, recipes, weights)`:
- it compares with the same accent- and case-folding the search already uses;
- it matches the start of the name or of one of its words;
- it orders by weight, then name with the collator;
- it returns at most eight.

Alternatives considered:
- Counting without decay: an item bought weekly a year ago would beat one bought weekly since last month.
- A shorter half-life (7 days): a monthly purchase would hardly ever be suggested.

### D7 Choosing

Shopping keeps `add(text, suggestion)`. A tapped suggestion adds the name with the typed quantity, and the field empties and keeps focus, so that the list shows the next most likely items.

Recipes:
- a tapped suggestion calls the existing `onOpenRecipe(localId)`;
- the field loses focus, so the list is gone when the user comes back;
- on both screens, closing the keyboard also clears the focus: a text field keeps its focus otherwise, and its list would stay over the content;
- the search text stays as it was.

### D8 Tests

On the JVM:
- **`shopping-catalog`:** `SuggestionsTest` is adapted to weights:
  - a name with the larger weight first;
  - equal weights by `lastBoughtAt`;
  - the catalog fill-up, open names left out, a word of the name, and the empty query.

  Coverage stays at the module's thresholds.
- **`app`, pure helpers:**
  - `likelihood`: six purchases in six weeks beat one yesterday; a future date counts by its distance; an empty list gives 0;
  - `recipeSuggestions`: word match, accents, order by weight then name, limit.
- **`data` (Robolectric with Room in memory):**
  - the triggers: a local tick-off adds one row;
  - the same `completedAt` written again, as by the server echo, adds none;
  - reopen and tick off again adds a second row;
  - a downloaded done task adds a row;
  - rows older than a year are dropped;
  - stopping to use a list removes its rows;
  - `recordCooking` adds a row, and deleting the recipe removes it.

  `MigrationTestHelper` runs 5 → 6: the purchases are seeded from done tasks, recipes, tasks and meals survive, and `6.json` matches.
- **Robolectric screen tests:**
  - **Bar:** at most 64 dp without insets, three labels, "Shopping" selected.
  - **Shopping:**
    - the field is below the last item and above the area bar;
    - focusing the empty field shows the list above the field, with `Milch` (six tick-offs) before `Brot` (one), and with `Milch`'s category symbol;
    - typing `m` shows history names first, then catalog items;
    - tapping a suggestion adds it with the typed quantity;
    - losing focus hides the list.
  - **Recipes:**
    - the search field is above the area bar, and "New recipe" is above the field;
    - the empty field suggests the planned and cooked recipes in order;
    - the empty field with nothing likely shows no list;
    - typing `lin` suggests matching recipes;
    - tapping a suggestion opens the recipe view.
  - The existing suggestion tests that expect chips below a field at the top (`ShoppingSuggestionsTest`, `ShoppingSuggestionsGermanTest`, helpers in `ShoppingTestBase`) are rewritten for the list above the field and the weights. Their tests of categories, store order and reopening stay.

On the device, the Pixel 8 with the debug build:
- the keyboard position of both fields and lists, because Robolectric does not raise an IME inset;
- the 64 dp bar with gesture navigation;
- that the purchase history fills from the real list after the update.

### D9 Offline and failures

Nothing here talks to the server. The histories are written in the same transaction as the task (trigger) or as a single insert (cooking), and reading them is local.

Failure modes:
- A failed insert of a cooking start is logged and ignored. It must not keep the cooking mode from opening.
- A trigger failure would fail the task write it belongs to. The triggers use only an insert guarded by `NOT EXISTS` and `DELETE`, which cannot violate a constraint. The migration test and the trigger tests guard them.

## Risks / Trade-offs

- [Floating keyboards, or Android 10 with the gesture bar, report insets differently, and the field or the list could sit too high or be covered] → `imePadding()` follows the reported inset. The device check covers the Pixel (Android 17), and the Android 10 check of app-updates 7.5 also looks at both fields.
- [The FAB above the bottom bar covers results while the keyboard is open] → acceptable for a short search. If the device check finds it in the way, the FAB is hidden while the search field has focus; the spec only requires it above the field.
- [Two devices of the household build different histories, because each records only what it sees] → each device sees every tick-off its syncs download. Only tick-offs that are undone before a sync, or overwritten by a later tick-off of the same item before this device syncs, are missed. That is acceptable for a ranking.
- [A rename of an item splits its history] → accepted; the new name builds its own count.
- [Triggers are invisible to Room's schema validation, and a later migration that recreates `tasks` would drop them] → `PurchaseTriggers` is the single source, and the migration test checks that they exist after 5 → 6. The KDoc of `TaskEntity` says that a migration recreating the table must call it again.
- [A large history slows the ranking] → at most a year of tick-offs per list, a few thousand rows, grouped in memory once per change of the list.

## Migration Plan

Room migration 5 → 6 creates `purchase` with its triggers and seeds it from the done tasks, and creates `recipe_use` empty. No server data changes. Rollback means reverting the commits. A device that already ran version 6 keeps the tables, and Room's fallback is not used, so a downgrade needs a reinstall, as with every earlier schema change.

## Open Questions

- The exact maximum height of the suggestion list (four and a half rows) can be tuned during the device check without changing the specs or tasks.
