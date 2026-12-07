# Design

## Context

See proposal.md for why. The state this design builds on:

- **`ingredient-parser`:** `ShoppingQuantity` holds a `Rational` value and an optional `ShoppingUnit`, writes and reads the stored form (`1.5 l`, `2 package`, `3`), and parses a quantity typed in front of a name (`fromInput`, counts 1–99, at most three decimals). `chips(unit)` gives six or eight typical values per unit for `QuantityChips`. A quantity typed without a name is rejected on purpose, because the input bar needs a name.
- **`data`:** `TaskRepository.change(localId, vararg edits)` stores several edits of one task as one pending change in one transaction (design D1 of atomic-item-edits). `ChoreRepository.renameRoom` already renames the first category of all chores of a list, one pending change per task, in one transaction, skipping tasks in conflict. `ShoppingPreferences` is a DataStore that the backup rules exclude.
- **`app`:**
  - `ItemDetailsSheet` is a fully open `ModalBottomSheet`; it keeps name, category and quantity in `rememberSaveable` and calls `onSave` when it closes;
  - `ShoppingUiState.categories` lists every category of the open list's items, sorted with the collator;
  - `categoryLook` and `CategoryBadge` draw the 36 dp symbol of a group, a letter or no category, with fixed colors (design D2/D3 of shopping-list-layout);
  - `newItemCategory` learns a category from items of the same name in the chosen lists;
  - navigation uses Navigation 3 `Route` keys; "Manage lists" is a route with its own ViewModel.

## Goals / Non-Goals

**Goals:**

- One tap per category and one swipe per quantity, without losing any value a user or another client stored.
- All logic that decides values (steps, typed quantities, unit given in advance, category names, bulk edits) is plain Kotlin and tested on the JVM.
- The stored formats, the sync and what other clients see stay unchanged (R1).

**Non-Goals:**

- Unifying `ChoreRepository.renameRoom` with the new bulk edit of shopping categories.
- Any change to the input bar, the recipe-to-shopping sheet or the conflict screen.

## Decisions

### D1: Wheel steps are a fixed table per unit in `ShoppingQuantity`

`ShoppingQuantity.steps(unit: ShoppingUnit?): List<ShoppingQuantity>` returns the table from the spec scenario "Steps of each unit"; `chips(unit)` and its table go away. The steps start fine (single counts, 10 g) and grow coarse up to household sizes (100 pieces, 50 packages, cans or bunches, 5000 g or ml, 50 kg or l); every former slider step and chip value is among them. `nearestStep` goes away as well: a value between the steps gets its own position (D3) instead of sitting on the closest step.

Alternatives considered:

- A computed logarithmic scale (equal ratios between positions). It produces odd values (0.37 l, 140 g) and misses the package sizes people actually buy (0.33 l, 0.7 l, 330 ml, 125 g).
- Even steps per unit (1 piece, 10 g, 0.1 l), compared in the mockup. Predictable, but up to 200 positions, so large values need long swiping.
- A truly endless wheel. Values beyond household sizes are rare and are typed; a bound keeps the wheel short and its last step meaningful.

### D2: A quantity typed on its own

`ShoppingQuantity.fromEntry(text: String): ShoppingQuantity?` reuses the private `typed` parsing of `fromInput` but requires that nothing follows the quantity and its unit. It accepts the same counts (whole, 1–99) and amounts (unit known, at most three decimals) as the input bar, with `.` or `,` as decimal separator and the German and English unit words the ingredient parser knows. It returns `null` for anything else, which the field shows as not readable; the item's quantity then stays as it was.

Alternative considered: a separate small regex parser in the app. It would drift from the input bar's rules and duplicate the unit words of O5.

### D3: A plain state holder for the details

A plain Kotlin class `ItemDetailsEditor` (in `app`, no Compose types) holds the name, the category, the stored quantity text, the wheel's unit and the quantity between the steps, if any, and offers `slide(position)`, `chooseUnit(unit)`, `type(text)`, `choose(category)` and `newCategory(name)`. It follows the spec rules:

- the stored quantity changes only through these operations, so a value off the steps or one Kombu cannot read survives until the user acts;
- `positions` is no quantity, then the steps of the unit with the quantity between the steps inserted in order of size; `position` is the index of the current quantity in it, 0 when there is none or Kombu cannot read it;
- the quantity between the steps is taken when the details open and when a readable quantity is typed, if it is in the wheel's unit and no step; it stays when the user turns the wheel away from it, so the wheel does not shift under the finger, and goes when the unit changes;
- `chooseUnit` keeps the number when it is a step of the new unit, else clears the quantity;
- `choose` on the chosen category clears it; a group is stored with `ShoppingCatalog.groupName` of the app language;
- `newCategory` picks an existing category that equals the name ignoring case, else uses the trimmed name.

The sheet keeps the editor's values in `rememberSaveable` (one small `Saver`, which also keeps the quantity between the steps) and calls the existing `onSave(name, category, quantity)` when it closes, so atomic saving (design D1 of atomic-item-edits) is untouched. JVM tests cover the editor without Compose.

### D4: Unit given in advance, learned like categories

`presetUnit(item, listId, everyList, collator): ShoppingUnit?` sits next to `newItemCategory` and uses the same order: the item's own readable quantity, else items of the same name (collator) with a readable quantity, the open list first, then open items, then the one ticked off last, then the one created last. `null` means a count. The ViewModel already combines `tasks.items(null)`; it exposes the items of every list in `ShoppingUiState` so the screen can compute the unit when it opens the sheet. Only the unit is learned, never a value, so opening the details never changes the item.

### D5: The category grid

- Order: `CatalogGroup.entries` (store order) minus hidden groups, unless the group is the item's; then own categories; then "…" and the gear.
- Own categories: `ShoppingUiState.categories` filtered by `GroupOrder.group(it) == null`, deduplicated by `lowercase(Locale.ROOT)` (the same rule as the letter colors), sorted with the collator.
- Layout: exactly two rows that scroll sideways: a `Row` with `horizontalScroll` of columns of two 48 dp circles, filled column by column in the order above. About 20 symbols do not need a lazy grid, and a plain row sits inside the sheet's scrolling column without nested lazy layouts.
- Cut column: `BoxWithConstraints` gives the visible width; when the columns do not fit, the gap between columns is chosen (at least 8 dp) so that the width holds whole columns plus half of the next, which shows that the grid scrolls. When they fit, the gap stays at 12 dp and nothing scrolls.
- Opening: a `LaunchedEffect` keyed on the sheet scrolls once to the chosen category's column, if it is outside the visible width; later choices do not scroll.
- No names under the symbols: the chosen name stays in the heading, and each circle's name is its content description.
- Drawing: `CategoryBadge` gets a size parameter (36 dp in the list, 48 dp in the grid); the chosen one gets a 3 dp ring in its own color with a 3 dp gap in the sheet color. Each circle is a selectable button (`Role.RadioButton`) with the category name as content description.
- "…" shows an inline text field with an "Add" button below the grid; the gear stores the details as closing does and opens the category screen. Back returns to the list, not to the sheet, so the sheet never shows values older than the bulk edit.

### D6: Bulk rename and remove in `TaskRepository`

`TaskRepository.renameCategory(listId: Long, from: String, to: String?): CategoryEditResult`, where `to = null` removes. In one transaction it:

- checks the list (`ReadOnly`, `ListGone`);
- takes every task of the list that is not deleted and whose shown version has a category equal to `from` ignoring case (`Locale.ROOT`), open or done;
- skips tasks in conflict and counts them;
- replaces each matching category with `to`, or drops it, and removes duplicates that a merge creates, keeping the first;
- stores each task as its own pending change (`CHANGED`, or `CREATED` for one not yet uploaded) and raises the change counter once.

It returns `Done(changed, leftOut)` or the refusal. The ViewModel shows "N items renamed" or "N items changed, M left out because of a conflict" as a snackbar and calls `sync.afterLocalChange()`. Counting the items for the screen and for the removal question uses the same matching, as a pure function over the list's items, so the number asked about is the number changed.

Alternative considered: calling `change` once per item from the ViewModel. It would raise the counter once per item, and a crash in the middle would leave half the items renamed, which R2 forbids.

### D7: Hidden groups are a device preference

`ShoppingPreferences.hiddenGroups: Flow<Set<CatalogGroup>>` and `setGroupHidden(group, hidden)`, stored as a string set of enum names; unknown names are ignored, so a later catalog change cannot break reading. The shopping DataStore is already excluded from backups. Not uploaded, so nothing reaches the server or other clients (R1).

### D8: The category screen

A new route `Route.Categories(listId)` with `CategoriesViewModel(listId, tasks, preferences, catalogs, sync)` and `CategoriesScreen`, built like "Manage lists": a top bar with back, the list name, a section of own categories with count, rename (dialog with a text field, prefilled) and remove (confirmation dialog naming the count), and a section of groups with switches. For a read-only or gone list the rename and remove actions are not shown. The screen works without network; changes are uploaded by the next sync like any other edit.

### D9: The quantity wheel

`QuantityWheel(positions, position, onChoose)` replaces the Material `Slider` in `QuantitySection`:

- **Layout:** a `LazyRow` of fixed 64 dp cells, one per position, with content padding of half the visible width minus half a cell, so the first and the last position can reach the center. A fixed mark and a light background sit at the center; the centered number is larger and bold, its neighbours smaller and dimmer, and both edges fade out.
- **Snapping:** `rememberSnapFlingBehavior` with `SnapPosition.Center`, so a fling runs over many positions and always stops on one. The centered position follows from `LazyListState.layoutInfo`; when it changes during a user scroll the wheel calls `onChoose`, so the heading follows the finger and closing the sheet mid-fling stores what is shown.
- **Tap:** each cell is a button that animates its position to the center and chooses it. A touch while the wheel still turns only stops the turn, as in any list: the scrollable takes that press, so no cell sees a click, and the number nearest the center is chosen. A tap on the cell resting at the center opens or closes the unit choice instead (see "Unit" for a cell only near the center).
- **Unit:** the unit's name, spelled out, and a small drawn arrow sit fixed under the center, over the row, so they stay while the numbers pass; they take no touches, which go to the centered cell; a long name shrinks to the cell's width, so that a tap on it is always a tap on the centered cell. The centered number sits on the line of its neighbours, and the wheel's height follows the font size (84 dp at the default size), so that number and unit never overlap. For screen readers the wheel gets a click action named after the unit choice; the label itself is hidden from them, and the state description adds the unit when the heading names none or another (no quantity, a count, or unreadable text). A long name shrinks down to 8 dp, a size that does not grow with the font, and ends with an ellipsis if even that is too wide. A tap opens the unit choice only when the number rests at the center, as after a snap; a number a touch stopped near the center, or a mouse scroll left there, is centered by the first tap, and the second opens the choice. The unit chip of the first version is gone (decision of 2026-12-07 from the mockup, variant D with the arrow).
- **Outside changes:** when the editor's position changes for another reason (opening, unit, typed text), the wheel jumps there with `scrollToItem`, without animation and without ticks. While a finger drags the wheel, a fling runs or a tap still turns it, the jump waits until the wheel rests, and it is made again if a scroll still runs right after it; until then no turn is chosen. A scroll that ends right after the jump, such as a screen reader's, stays, and the number it leaves at the center is chosen without a tick, so the wheel and the heading always agree. After ten tries the move gives up the same way, and a scroll that still runs then ticks and chooses as usual.
- **Haptics:** a tick through `LocalHapticFeedback` for each change of the centered position caused by the user's scroll or tap, never for outside changes. The wheel reads the center once a frame, so positions that pass within one frame share one tick. It goes through the view's haptic feedback, which the system leaves silent when touch feedback is off or the phone has no vibrator.
- **Screen readers:** the row's semantics are those of a slider: `progressBarRangeInfo` over the positions, `stateDescription` with the quantity as the heading shows it, and `setProgress`, so TalkBack moves it one position per swipe. The cells are hidden from screen readers to keep the focus on one control.

Alternatives considered:

- Keeping the Material slider. 22 positions on a narrow phone are hard to hit, and every further step makes it worse.
- A vertical number picker. It needs height the sheet does not have.
- A wheel library. Not needed for a snapping lazy row, and every dependency must be checked for its license.

### Offline behaviour and failure modes

Nothing in this change talks to the server directly. Every edit is stored locally first and uploaded by the existing task sync. A bulk edit that a sync turns into conflicts later is handled per item by the existing conflict screen. If the list became read-only or gone between opening the screen and confirming, the repository refuses and stores nothing; the screen shows the existing refusal notice.

### Test strategy

- **JVM, `ingredient-parser`:** the step table for every unit, every former chip value among the steps, `fromEntry` for German and English input (`0,7 l`, `0.7 l`, `3 Dosen`, `2`, `500g`), and rejections (`etwa zwei`, `2-3`, `150` as a count, `0,1234 l`, text after the unit). Coverage stays above the module threshold; `chips` and `nearestStep` tests are replaced.
- **JVM (Robolectric), `data`:** `renameCategory` renames open and done items, ignores case, merges without duplicates, removes, skips conflicts and counts them, refuses read-only and gone lists without writing, raises the counter once; `ShoppingPreferences` stores and reads hidden groups and ignores unknown names.
- **JVM, `app`:** `ItemDetailsEditor` (slide, unit change with and without the step, typed text, off-step and unreadable values kept, the position between the steps below, between and above the steps, kept after turning away and back, gone after a unit change, choose and clear, new category matching), `presetUnit`, own-category derivation.
- **JVM (Robolectric Compose), `app`:** the sheet layout (delete beside the name, no "Done"), the wheel sets and clears through its slider semantics and by tapping a number, ticks counted with a fake `HapticFeedback` (none on opening or choosing a unit), heading text in German, the unit under the center and its tap, typed quantity, the grid in two rows filled column by column and scrolled to a chosen category out of view, grid choose and clear, new category, hidden group shown only for the item's own group, gear opens the screen; the category screen with rename, merge notice, removal question and read-only state.
- **Device:** a manual check on a phone that the wheel turns, flings and stops cleanly on every step, ticks can be felt, the grid's cut column shows that it scrolls, and the sheet fits without scrolling at the default font size. It is not automated; Robolectric cannot judge flings or vibration.

## Risks / Trade-offs

- [A rename touches many done items, so one sync uploads many changes] → The count is shown before removing and after renaming; the uploads use the existing sync, which already handles many pending changes in one run.
- [Large values need long swiping] → Steps grow coarse, a fling runs over many positions, and the free entry covers anything beyond. The device check confirms it.
- [A tick for each position during a fast fling may feel like a buzz] → The tick is the lightest system type; the device check judges it, and limiting ticks to settled positions is the fallback.
- [The cut column depends on the screen width] → The gap is computed from the visible width, with a floor of 8 dp; on very wide screens everything fits and nothing is cut.
- [Leaving the sheet for the gear loses the open sheet] → The details are stored first, so nothing is lost; back shows the list with the item already saved.
- [A merge by rename cannot be undone in one step] → The rename dialog says when the new name already exists and that both will become one.
- [Removing the chips removes the one-tap values such as `2 packages`] → The wheel's steps include every old chip value, and a tap on a number chooses it.

## Migration Plan

No data migration: stored quantities and categories keep their format. The hidden-groups preference starts empty. Rollback is reverting the change; an older version ignores the new preference key.
