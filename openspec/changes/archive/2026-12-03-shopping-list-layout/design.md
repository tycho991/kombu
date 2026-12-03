# Design

## Context

See proposal.md for why. The state this design builds on:

- **`shopping-catalog`** (pure Kotlin): `CatalogGroup` holds the thirteen language-neutral group keys in store order. `GroupOrder` maps the normalized group names of every catalog language to the group's ordinal and offers only `rank(category): Int?`. `ShoppingCatalogs` in the app loads it once, and `ShoppingListViewModel` hands it to `ItemGrouping`.
- **`app`, list:** `Items` in `ShoppingItems.kt` emits a `GroupHeader` per group and then an `ItemRow` per item. `ItemRow` is a 48 dp row: checkbox, quantity in front of the name, markers below, a warning icon for conflicts. `indexOf` counts the headers to scroll to the item a duplicate points out.
- **`app`, input:** `AddItemBar` is the `Scaffold`'s `bottomBar`, with `imePadding`, and shows the suggestion chips above the field (design D8 of shopping-suggestions, chosen for thumb reach).
- **Icons:** every icon is a vector drawable copied from Material Icons with a comment that names the icon and its Apache-2.0 license.
- **Sync status, shopping:** `StatusLine` in `ShoppingStatus.kt` is a 40 dp row above the items. It shows the last sync or the problem, the pending changes and conflicts, and "Sync now" or "Sign in". `ShoppingUiState` carries `running`, `problem`, `lastSuccessAt` and `counts` for it.
- **Sync status, recipes:** `SyncStatusBar` sits above the recipe list. It shows the last sync or the problem, the pending changes and an "N to resolve" button that opens the attention filter. Tapping it pushes `Route.SyncStatus`, which shows `StartScreen`, a full-screen status built from `StartViewModel`, with "Sync now" and "Sign in again". Nothing else opens that route.
- **Theme:** `KombuTheme` uses dynamic colors on Android 12 and later, so the app's own colors change with the wallpaper.
- **Tests:** the shopping screens are tested with Robolectric and Compose UI tests in `app/src/test`. `ShoppingTestBase` finds nodes by text and compares their positions with `top` and `left`.

## Goals / Non-Goals

**Goals:**

- One rule decides symbol and color from the category alone, the same on every device and in every app language, and it is tested on the JVM.
- The groups stay in the order and with the members they have today; only their look changes.
- The list stays usable with a screen reader although the headers are gone.
- One rule decides the state of the status light for both lists, and it is tested on the JVM.
- Both lists share one status light and one status sheet, so they cannot drift apart.

**Non-Goals:**

- Changing `ItemGrouping`, the sort order or the stored data.
- Theming the category colors with the dynamic colors.
- Changing the sync itself, its triggers, or the sync state the view models already read.

## Decisions

### D1 `GroupOrder.group` names the catalog group of a category

`GroupOrder` gets `group(category: String): CatalogGroup?` beside `rank`, built from the same normalized names of every catalog language. `rank` becomes `group(category)?.ordinal`, so the order and the symbol can never disagree about which categories are groups. It is public API of a pure Kotlin module, so it gets KDoc and JVM tests (both languages, case, a non-group).

Alternatives considered:

- A second lookup in the app from the localized group names. It would repeat the normalization of `GroupOrder` and could drift from it.
- Deciding the symbol from the item's name through the catalog's item lookup. An item the household put into `Kasse` would then show a symbol that contradicts its group; the symbol has to follow the category, which is what decides the group.

### D2 `CategoryLook`: symbol and color from the category

A small pure function in the app, `categoryLook(category: String?, order: GroupOrder?): CategoryLook`, returns one of:

- `Group(group: CatalogGroup)` when `order.group(category)` finds one;
- `Letter(letter: String, colorIndex: Int)` for any other category: the first code point of the trimmed category, upper-cased with the app locale, and the index into a fixed palette from `category.trim().lowercase(Locale.ROOT).hashCode()`, taken modulo the palette size and made non-negative. `String.hashCode` is specified by the Java platform, so every device computes the same index;
- `None` for an item without category, or a category that is blank after trimming.

While the catalogs are still loading (`order == null`), every category is a `Letter`; this lasts only until the first emission and matches how the grouping already treats a missing order.

`CategoryBadge(look, done)` draws a 36 dp circle with a 20 dp white symbol or letter, so the row keeps its 48 dp height. Done items draw the badge at 38 % opacity.

Alternatives considered:

- A hash of the category in the app language's collation key. It is not stable across Android versions and locales; `Locale.ROOT` lower case is.
- Assigning colors to household categories in the order they appear. The color would change as categories come and go, and differ between devices.

### D3 Symbols and colors

Each group gets a Material Icons symbol, copied as a vector drawable like the existing icons, and a fixed color:

| Group | Symbol (Material Icons) | Color | Contrast of the white symbol |
|---|---|---|---|
| PRODUCE | `eco` | `#2E7D32` (green) | 5.1:1 |
| BAKERY | `bakery_dining` | `#A0522D` (brown) | 5.6:1 |
| MEAT_FISH | `set_meal` | `#C62828` (red) | 5.6:1 |
| COLD_SHELF | `kitchen` | `#0277BD` (light blue) | 4.8:1 |
| STAPLES | `rice_bowl` | `#9E7B00` (amber) | 4.0:1 |
| CANS_JARS | `inventory_2` | `#546E7A` (blue grey) | 5.4:1 |
| SPICES_SAUCES | `soup_kitchen` | `#E64A19` (deep orange) | 3.9:1 |
| BREAKFAST | `free_breakfast` | `#6D4C41` (orange brown) | 7.6:1 |
| SWEETS_SNACKS | `cake` | `#C2185B` (pink) | 5.9:1 |
| DRINKS | `local_drink` | `#283593` (blue) | 10.4:1 |
| FROZEN | `ac_unit` | `#00838F` (cyan) | 4.5:1 |
| PERSONAL_CARE | `spa` | `#7B1FA2` (purple) | 8.2:1 |
| HOUSEHOLD | `cleaning_services` | `#00695C` (teal) | 6.6:1 |
| no category | `label` | `#E6E0E9` with a `#49454F` symbol; swapped in the dark theme | 7.2:1 |

The colors are the ones of the mockups (see "Sketches" below). They are mid-tone shades, so that the white symbol has a contrast of at least 3:1 (WCAG 1.4.11 for graphical objects) and they work on light and dark surfaces alike. They live as constants in one file of the app (`CategoryColors.kt`); colors are not user-visible text, so R5 does not ask for resources. The letter palette reuses the thirteen group colors; the letter instead of a symbol tells household categories apart from catalog groups. As built, the neutral badge swaps its two colors in the dark theme, where the light circle glared next to the mid-tone ones (seen in the check of task 3.3).

The categories are fixed colors, not taken from the dynamic theme, because members compare the list on different phones and should see the same color for the same group. A symbol that does not exist in Material Icons baseline, or reads badly at 20 dp, may be replaced by another Material Icons symbol during implementation; the table is updated with it.

Alternatives considered:

- Emoji as symbols. Their look differs per device and vendor, which defeats the point of a shared look.
- A new icon dependency (for example the Compose extended icons artifact). It would add a large library for fourteen icons; copying the paths is how the project already does it.

### D4 The row

`ItemRow` becomes: `CategoryBadge`, 12 dp gap, a column with the name (weight 1) and the markers, the quantity (`labelLarge`, `onSurfaceVariant`, end-aligned, no wrap), the conflict icon when there is one, and the checkbox at the end. The row keeps its click target for the details and its highlight for a duplicate.

For screen readers, the badge carries the category name, or `shopping_no_category`, as its content description, so each item is read as "Kühlregal, Milch, 2, not checked". No new string is needed.

### D5 No headers

`Items` stops emitting `GroupHeader` items; the lazy list holds only rows and the "Done" section. `indexOf` no longer counts headers. The group order and the members of each group come from `ItemGrouping` as before, so items of one category stay together and the badges form runs of one color.

The maintainer chose no separator between groups (proposal). If runs of household categories turn out to be hard to tell apart, a small gap between groups can be added later without changing the spec.

### D6 The input field at the top

The `Scaffold`'s `topBar` becomes a column: the existing `ShoppingTopBar`, then the field, then the suggestion row. `AddItemBar` is split into `AddItemField` (the field in a search-style shape: filled, fully rounded, a leading add icon, the existing hint `shopping_add_hint`, and the trailing add button) and the existing `SuggestionRow`, now placed below the field. The `bottomBar` is dropped, and the content gets `imePadding` so the end of the list and the "Done" section stay reachable above the keyboard. Read-only lists show neither field nor suggestions, as today.

The hint stays "Add an item" / "Eintrag hinzufügen"; no text of the reference app is taken over (R6).

As built, the trailing button is an upward arrow, as in a message field, and shows only while text is typed; with an empty field, the leading add icon is the only symbol.

Alternatives considered:

- The field inside the `TopAppBar` as its title. The title already opens the list menu, and putting both in one bar makes either harder to hit.
- Keeping the suggestions above the field. Above the field is the title bar; the suggestions would cover it.

### D7 `syncLight`: the state of the status light

A pure function in the app, `syncLight(running, problem, pending, attention): SyncLight`, decides the light from the sync state the view models already have. `attention` counts conflicts and refused changes. It returns `SyncLight(state, running)`, where `state` is one of:

- `RED` when `attention > 0`, or when `problem` is anything but `Offline` (credentials rejected, server error, Cookbook missing or too old);
- `YELLOW` when `problem == Offline` or `pending > 0`;
- `GREEN` otherwise, including before the first sync has finished. Before the first sync there is nothing to upload yet, and the sheet says "Not synced yet".

`running` does not change `state`: while a sync runs, the light keeps the color of the state before it and shows the turning-arrows sign (spec sync-indicator, "Sync in progress"). The view models compute the light the same way for both lists: the shopping list from `ShoppingUiState`, with refused uploads from the items marked not uploaded; the recipe list from the sync status and its attention count.

`SyncStatusLight(light, onClick)` is an `IconButton` in the title bar's actions. It draws a 22 dp circle with a 14 dp sign:

| State | Color | Sign (Material Icons) |
|---|---|---|
| GREEN | `#2E7D32` | `check` |
| YELLOW | `#F9A825`, with a `#1D1B20` sign (8.7:1) | `arrow_upward` |
| RED | the theme's `error` | `priority_high` |
| running | the color of the state before | `sync`, rotating |

The sign makes the states distinguishable without color vision. The content description names the state, for example "Sync: 2 changes waiting" or "Sync: sign in again", and ends with the action, "Show details". This needs new string resources in English and German.

Alternatives considered:

- A dot without a sign, as on a real traffic light. It relies on color alone, which fails WCAG 1.4.1.
- Hiding the light while green. The user chose three colors (green stays visible).

### D8 One status sheet for both lists

`SyncStatusSheet` is a `ModalBottomSheet` with the light's sign and state as its heading, the time of the last successful sync, the problem as `problem.message()` (the existing texts), the counts with the existing `sync_pending` and conflict plurals, and a progress indicator while a sync runs. Its action is "Sync now", or "Sign in again" when the credentials were rejected. The callers fill in extras:

- the recipe list adds the recipe count and, when there are conflicts or refused uploads, a button "Show N recipes" that closes the sheet and selects the attention filter;
- the shopping list adds its conflict count (as built: the sheet's own counts are the pending changes, so each list adds its conflicts).

The recipe list's sheet reads the sync state that `RecipeListViewModel` already combines for the list (status, running, attention count), so no second view model is needed; "Sync now" and pulling call the scheduler's `syncNow` passed in by `KombuApp`. `StartScreen`, `StartViewModel`, `Route.SyncStatus` and its entry in `KombuApp` are removed; `SyncStatusBar` goes with them. `formatTime` and `SyncProblem.message()` move to `ui/sync`. The sheet opens fully expanded and scrolls, so its action is never below the screen's edge.

Alternatives considered:

- Keeping the full-screen status for the recipes and a sheet for the shopping list. Two looks for the same thing; the sheet is quicker to dismiss.
- A popup menu at the light. Too small for the problem texts, which can run over three lines.

### D9 Pulling down

Both lists are wrapped in Material 3's `PullToRefreshBox`. Its `isRefreshing` is the view model's `running`, and `onRefresh` calls the existing `syncNow`. A sync started by pulling therefore shows the same running state as one started by the sheet or by the sync triggers. For the shopping list, the box wraps the lazy list below the input field, so pulling starts at the first item and not at the field. Read-only and gone lists can be pulled as well (spec sync-indicator, "Pull to sync"). When the list is empty, the empty text sits in a scrollable column, so it can still be pulled.

Alternatives considered:

- Only the light's sheet offers "Sync now". The user asked for pulling, which is the usual gesture on Android.

## Risks / Trade-offs

- [Without headers, group names are no longer visible] → The badge's content description names the category for screen readers, and the details show it. Catalog groups have distinct symbols; household categories have their letter.
- [Two household categories can get the same color, and can start with the same letter] → Accepted: the order still keeps each category together, and the details show the name. Choosing colors by hand is out of scope.
- [The field at the top is out of thumb reach on tall phones] → This was the trade-off behind D8 of shopping-suggestions; the maintainer chose the top now. Suggestions below the field stay close to it while the keyboard is open.
- [Fixed colors may clash with some dynamic themes] → Mid-tone colors with white symbols read on light and dark surfaces; they are checked in both themes during implementation.
- [The time of the last sync and the pending count are no longer visible without a tap] → The light turns yellow or red whenever anything waits or needs the user, so a quiet green light really means nothing to do (R2).
- [Pulling down is not discoverable for everyone] → The sheet offers "Sync now" as well, and Kombu keeps syncing by itself after every change.
- [Yellow while offline looks like a problem in a supermarket without reception] → This is intended: it tells the user that ticked-off items are not shared yet. It is not red, because Kombu uploads them by itself later.
- [Removing `Route.SyncStatus` breaks a saved back stack that holds it] → The back stack is rebuilt from the start area on each start (`rememberNavBackStack(current.startArea.root)`); the implementation checks that no saved state restores the removed route.
- [Tests that find group headers by text break] → They are rewritten to find the badges by content description; the order tests keep their expectations. The same goes for the tests of the status line, the sync status bar and `StartScreen`, which move to the light and the sheet.

## Migration Plan

Nothing is stored or migrated. The change ships with the next dev release; going back is reverting the commits.

## Sketches

The layout was agreed on mockups on a design canvas outside the repository. They show, for the record:

- **The list today**, for comparison.
- **The new list, light:** the field at the top, symbols, quantities at the end, the "Done" section, and the status light in green. Two levers were tried there: a badge size of 32–40 dp (36 dp kept) and a small gap between groups (left out, D5).
- **Typing "b":** the suggestion chips below the field.
- **Dark theme:** the remaining groups, a household category (`Kasse` → `K`), an item without category, an item in conflict, and the light in red.
- **Pulling down:** the indicator, and the light with turning arrows.
- **The status sheet:** offline with three changes waiting.
- **The light's states:** green with a check mark, yellow with an upward arrow, red with an exclamation mark, and turning arrows.
- **The category symbols and colors:** the table of D3.

The mockups used simplified line drawings for the symbols; the app uses the Material Icons of D3 and D7. They used Material 3's baseline colors, while the app follows the dynamic colors except for the category and light colors, which are fixed.

