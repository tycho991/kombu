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

- One tap per category and one drag per quantity, without losing any value a user or another client stored.
- All logic that decides values (steps, typed quantities, unit given in advance, category names, bulk edits) is plain Kotlin and tested on the JVM.
- The stored formats, the sync and what other clients see stay unchanged (R1).

**Non-Goals:**

- Unifying `ChoreRepository.renameRoom` with the new bulk edit of shopping categories.
- Any change to the input bar, the recipe-to-shopping sheet or the conflict screen.

## Decisions

### D1: Slider steps are a fixed table per unit in `ShoppingQuantity`

`ShoppingQuantity.steps(unit: ShoppingUnit?): List<ShoppingQuantity>` returns the table from the spec scenario "Steps of each unit"; `chips(unit)` and its table go away. The slider has `steps.size + 1` positions, position 0 being no quantity. A helper `ShoppingQuantity.nearestStep(quantity, steps): Int` places the thumb for a value that is not a step: the step with the smallest ratio distance (|log(a/b)|), so 0.4 l sits at 0.33 l or 0.5 l, never far away.

Alternatives considered:

- A computed logarithmic scale (equal ratios between positions). It produces odd values (0.37 l, 140 g) and misses the package sizes people actually buy (0.33 l, 0.7 l, 330 ml, 125 g).
- A continuous slider with rounding. Hard to hit exact values on a phone, and every value needs rounding rules per unit.

### D2: A quantity typed on its own

`ShoppingQuantity.fromEntry(text: String): ShoppingQuantity?` reuses the private `typed` parsing of `fromInput` but requires that nothing follows the quantity and its unit. It accepts the same counts (whole, 1–99) and amounts (unit known, at most three decimals) as the input bar, with `.` or `,` as decimal separator and the German and English unit words the ingredient parser knows. It returns `null` for anything else, which the field shows as not readable; the item's quantity then stays as it was.

Alternative considered: a separate small regex parser in the app. It would drift from the input bar's rules and duplicate the unit words of O5.

### D3: A plain state holder for the details

A plain Kotlin class `ItemDetailsEditor` (in `app`, no Compose types) holds the name, the category, the stored quantity text and the slider unit, and offers `slide(position)`, `chooseUnit(unit)`, `type(text)`, `choose(category)` and `newCategory(name)`. It follows the spec rules:

- the stored quantity changes only through these operations, so a value off the steps or one Kombu cannot read survives until the user acts;
- `chooseUnit` keeps the number when it is a step of the new unit, else clears the quantity;
- `choose` on the chosen category clears it; a group is stored with `ShoppingCatalog.groupName` of the app language;
- `newCategory` picks an existing category that equals the name ignoring case, else uses the trimmed name.

The sheet keeps the editor's values in `rememberSaveable` (one small `Saver`) and calls the existing `onSave(name, category, quantity)` when it closes, so atomic saving (design D1 of atomic-item-edits) is untouched. JVM tests cover the editor without Compose.

### D4: Unit given in advance, learned like categories

`presetUnit(item, listId, everyList, collator): ShoppingUnit?` sits next to `newItemCategory` and uses the same order: the item's own readable quantity, else items of the same name (collator) with a readable quantity, the open list first, then open items, then the one ticked off last, then the one created last. `null` means a count. The ViewModel already combines `tasks.items(null)`; it exposes the items of every list in `ShoppingUiState` so the screen can compute the unit when it opens the sheet. Only the unit is learned, never a value, so opening the details never changes the item.

### D5: The category grid

- Order: `CatalogGroup.entries` (store order) minus hidden groups, unless the group is the item's; then own categories; then "…" and the gear.
- Own categories: `ShoppingUiState.categories` filtered by `GroupOrder.group(it) == null`, deduplicated by `lowercase(Locale.ROOT)` (the same rule as the letter colors), sorted with the collator.
- Layout: a `FlowRow` of 48 dp circles inside the sheet's scrolling column, with as many per row as fit. A lazy grid is not used because it cannot sit inside the scrolling sheet.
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

### Offline behaviour and failure modes

Nothing in this change talks to the server directly. Every edit is stored locally first and uploaded by the existing task sync. A bulk edit that a sync turns into conflicts later is handled per item by the existing conflict screen. If the list became read-only or gone between opening the screen and confirming, the repository refuses and stores nothing; the screen shows the existing refusal notice.

### Test strategy

- **JVM, `ingredient-parser`:** the step table for every unit, `nearestStep` for values between, below and above the steps, `fromEntry` for German and English input (`0,7 l`, `0.7 l`, `3 Dosen`, `2`, `500g`), and rejections (`etwa zwei`, `2-3`, `150` as a count, `0,1234 l`, text after the unit). Coverage stays above the module threshold; `chips` tests are replaced.
- **JVM (Robolectric), `data`:** `renameCategory` renames open and done items, ignores case, merges without duplicates, removes, skips conflicts and counts them, refuses read-only and gone lists without writing, raises the counter once; `ShoppingPreferences` stores and reads hidden groups and ignores unknown names.
- **JVM, `app`:** `ItemDetailsEditor` (slide, unit change with and without the step, typed text, off-step and unreadable values kept, choose and clear, new category matching), `presetUnit`, own-category derivation.
- **JVM (Robolectric Compose), `app`:** the sheet layout (delete beside the name, no "Done"), slider sets and clears, heading text in German, unit chip text, typed quantity, grid choose and clear, new category, hidden group shown only for the item's own group, gear opens the screen; the category screen with rename, merge notice, removal question and read-only state.
- **Device:** a manual check on a phone that the slider is easy to hit at every step and that the sheet fits without scrolling at the default font size. It is not automated.

## Risks / Trade-offs

- [A rename touches many done items, so one sync uploads many changes] → The count is shown before removing and after renaming; the uploads use the existing sync, which already handles many pending changes in one run.
- [Up to 19 slider positions on a narrow phone are tight] → The table stays at most 19 steps; the free entry covers anything else. The device check confirms it.
- [Leaving the sheet for the gear loses the open sheet] → The details are stored first, so nothing is lost; back shows the list with the item already saved.
- [A merge by rename cannot be undone in one step] → The rename dialog says when the new name already exists and that both will become one.
- [Removing the chips removes the one-tap values such as `2 packages`] → The slider steps include every old chip value except `10` and `12` bunches, which the free entry still accepts.

## Migration Plan

No data migration: stored quantities and categories keep their format. The hidden-groups preference starts empty. Rollback is reverting the change; an older version ignores the new preference key.
