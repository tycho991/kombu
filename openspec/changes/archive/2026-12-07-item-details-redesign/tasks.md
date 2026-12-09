# Tasks

## 1. Quantities in `ingredient-parser`

- [x] 1.1 Add `ShoppingQuantity.steps(unit)` with the table of the spec scenario "Steps of each unit" and `ShoppingQuantity.nearestStep(quantity, steps)` (design D1); remove `chips(unit)` and its table. Write KDoc for both. Verify with `ShoppingQuantityTest`:
  - each unit's steps equal the spec table, and every step's stored form reads back as the same quantity;
  - `nearestStep` places 0.4 l, 5 g, 2000 g and 7 pieces on the closest step by ratio.
- [x] 1.2 Add `ShoppingQuantity.fromEntry(text)` on top of the shared `typed` parsing (design D2), with KDoc. Verify with tests:
  - `0,7 l`, `0.7 l`, `500g`, `3 Dosen`, `2 packages` and `2` are read;
  - `etwa zwei`, `2-3`, `ca. 200 g`, `150` as a count, `0,1234 l` and `2 l Milch` give `null`;
  - `fromInput` behaves as before (existing tests stay green).

  `./gradlew :ingredient-parser:check` passes with the module's coverage threshold.

## 2. Bulk category edits and hidden groups in `data`

- [x] 2.1 Add `TaskRepository.renameCategory(listId, from, to)` and its result type `CategoryEditResult` (design D6), with KDoc. Verify with Robolectric tests in `TaskRepositoryTest` (spec "Renaming an own category", "Removing an own category"):
  - open and done items with the category in any case are renamed, each as its own pending change, and the change counter rises once ("Rename");
  - renaming to an existing category merges without duplicate categories ("Merging");
  - `to = null` removes the category ("Remove after asking");
  - items in conflict keep their category and are counted as left out ("An item in conflict");
  - read-only and gone lists are refused and nothing is written;
  - an item not yet uploaded stays `CREATED`.
- [x] 2.2 Add `hiddenGroups` and `setGroupHidden` to `ShoppingPreferences` (design D7), with KDoc. Verify in `ShoppingPreferencesTest`: groups are stored and read back, showing a group again removes it, unknown stored names are ignored, an unreadable file gives an empty set.

  `./gradlew :data:check` passes with the module's coverage threshold.

## 3. Logic of the details in `app`

- [x] 3.1 Add `ItemDetailsEditor` (design D3). Verify with JVM tests:
  - `slide` sets a step or clears; `chooseUnit` keeps the number when it is a step of the new unit and clears it otherwise ("Another unit with the same number", "Another unit without that step");
  - `type` sets the quantity and unit for readable text and keeps the quantity for other text ("Typing a bottle size", "Text that is not a quantity");
  - an off-step value and an unreadable stored value stay unchanged without a user action ("A value without step", "A quantity Kombu cannot read");
  - `choose` sets and clears, and stores a group in the app language ("Choosing and clearing", "A group written in the other language");
  - `newCategory` picks an existing category ignoring case ("A name that exists").
- [x] 3.2 Add `presetUnit` beside `newItemCategory` and expose the items of every list in `ShoppingUiState` (design D4). Verify with JVM tests for "From the item", "Learned from the list" and "Nothing to learn from", and that the open list wins over another list.
- [x] 3.3 Add the derivation of own categories and of the grid entries, including hidden groups (design D5). Verify with JVM tests for "Groups first", "Same category in two spellings", "A hidden group" and "The item's own group stays visible".

## 4. The new item details sheet

- [x] 4.1 Add the string resources in `values/` and `values-de/`: the spelled-out unit names for the chip, the quantity and category headings, "No category" in the heading, the "not readable" message, the field labels for the typed quantity and a new category, "Add", and the content descriptions for delete, new category and manage categories. Remove the strings that are no longer used ("Done" of the details, "None" of the chips). Android Lint shows no unused or missing translations.
- [x] 4.2 Give `CategoryBadge` a size parameter and add the category grid composable with the ring for the chosen category, `Role.RadioButton` semantics, the "…" field and the gear button (design D5). Verify with a Robolectric Compose test: choosing and clearing updates the heading, and a screen reader hears the name and the chosen state.
- [x] 4.3 Add the quantity slider with the heading value and the unit chip, which opens the unit choice and the typed quantity field; delete `QuantityChips` (spec "Setting a quantity with a slider", "The unit chip and typed quantities"). Verify with Robolectric Compose tests in German: "Two packages", "Clearing", "The unit spelled out" and "Typing a bottle size" through the UI, with the slider's state description in the app language.
- [x] 4.4 Rewrite `ItemDetailsSheet` around `ItemDetailsEditor`: the name with the delete button beside it, the quantity, the category grid, no "Done" button, saving on close (spec "Layout of the item details", "Editing and deleting items"). Wire the unit given in advance and the hidden groups from `ShoppingListViewModel`. Adapt `ItemDetailsAndConflictTest` and verify "Giving a category", "Deleting with undo", "Name, category and quantity at once", "Closing stores" and "Delete beside the name"; the read-only list still shows the details disabled.

## 5. Category management

- [x] 5.1 Add `Route.Categories(listId)`, `CategoriesViewModel` and the entry in `ShoppingEntries`; the gear stores the details and opens the screen, back returns to the list (design D5, D8). Verify with a Robolectric test that tapping the gear saves a changed quantity and shows the screen.
- [x] 5.2 Build `CategoriesScreen`: own categories with their item count, rename dialog (with the note when the name exists), removal question naming the count, group switches; no rename or remove for a read-only list (spec "Managing the categories of a list"). Add its strings in `values/` and `values-de/`, including the plurals for item counts and the result snackbar. Verify with Robolectric Compose tests: "Own categories with their items", "A read-only list", "Rename", "Merging", "An item in conflict" (snackbar text), "Remove after asking", "Not confirmed" and hiding a group.

## 6. Quantity wheel and two-row grid (revision of 2026-12-07)

- [x] 6.1 Replace the table of `ShoppingQuantity.steps(unit)` with the new one of the spec scenario "Steps of each unit" and remove `nearestStep` with its tests (design D1); update the KDoc. Verify with `ShoppingQuantityTest`: each unit's steps equal the spec table, every step's stored form reads back as the same quantity, and every former chip value is a step. `./gradlew :ingredient-parser:check` passes with the module's coverage threshold.
- [x] 6.2 Give `ItemDetailsEditor` the quantity between the steps and `positions` (design D3), keep it in the `Saver`, and drop the use of `nearestStep`. Verify with JVM tests (spec "Quantities between the steps of the wheel"): `0.4 l` gets a position between `0.33` and `0.5` and is chosen; `5 g` sits after no quantity and `200` pieces after `100`; turning away and back keeps `0.4 l`; a unit change drops the position; a typed `0,4 l` gets one; an unreadable quantity is at position 0; save and restore keep it.
- [x] 6.3 Add `QuantityWheel` (design D9) and use it in `QuantitySection` instead of the slider. Verify with Robolectric Compose tests in German (spec "Setting a quantity with a wheel", "Feedback of the wheel"): "Two packages" and "Clearing" through the slider semantics, "Tapping a number" by a click on `10`, "A value without step" and "Beyond the last step" by the shown numbers, "With a screen reader" by the state description `3 Packungen` after one step, and "Ticks while turning" with a fake `HapticFeedback` that counts ticks after a tap three positions away and counts none on opening, choosing a unit or typing. Adapt the existing quantity tests of 4.3 and 4.4 to the wheel.
- [x] 6.4 Lay out the category grid in two rows that scroll sideways, with the cut column and the scroll to the chosen category on opening (design D5). Verify with Robolectric Compose tests at a width of 411 dp (spec "Two rows of the category grid"): "Two rows that scroll" (the first column holds `Obst & Gemüse` above `Brot & Backwaren`, a later symbol is reached by swiping) and "The chosen category out of view" (`Baumarkt` is displayed after opening). The grid tests of 4.2 stay green.
- [x] 6.5 Update the string resources in `values/` and `values-de/` for the wheel (its label for screen readers and the label of the first position), remove the slider strings no longer used, and check that Android Lint shows no unused or missing translations.

- [x] 6.6 Move the unit from the chip into the wheel (design D9, "Unit"): the spelled-out name with a drawn arrow fixed under the center, a tap on the centered number opens or closes the unit choice and the typed field, a click action for screen readers; remove the chip and its strings, add the action's string in `values/` and `values-de/`. Verify with Robolectric Compose tests (spec "The unit and typed quantities"): "The unit spelled out" by the label under the center, "Opening the unit choice" by a tap on the center that keeps `500 g`, a tap on another number still only turns the wheel, and the screen reader's click opens the choice; adapt the tests that used the chip.

## 7. Integration

- [x] 7.1 Run `./gradlew check` and confirm all quality gates are green: coverage thresholds of every module, detekt, ktlint formatting, Android Lint, no compiler warnings, no new baseline or unexplained suppression. (Passed again on 2026-12-07 after the revision and after 6.6.)
- [x] 7.2 Install a debug build on a phone and check by hand: the sheet fits without scrolling at the default font size; the wheel turns, flings and stops cleanly on every step, and its ticks can be felt without buzzing; the grid shows two rows with a cut column, the right groups and own categories, and opens at the chosen category; a rename uploads and shows up in Nextcloud Tasks (R1); the rename dialog fits at phone width. Note the result in the task.
  - Result (2026-12-07, Pixel 8, API 37, release v0.2.0-dev.15): the sheet fits without scrolling; the unit sits under the centered number with its arrow; a tap on the centered number opens and closes the unit choice; the wheel flings and stops on a step; the grid shows two rows with a cut column and the chosen group ringed; at font size 200 % nothing overlaps. Side finding outside this change: at 200 % the area bar wraps "Household" in German. After a font size change with the details open, one item showed no category; a test that restores the saved state keeps the category, so a stray touch is the likely cause.
  - Skipped on the maintainer's decision: the feel of the ticks (touch feedback is off on the test phone, so the wheel stays silent as specified), TalkBack, the rename upload to Nextcloud Tasks and the rename dialog at phone width.

## Workflow follow-up

- Run a code review at level high over the change before the next dev tag, as AGENTS.md requires; for the revision, it covers everything since v0.2.0-dev.13.
- Archive the change after the device check is accepted.
