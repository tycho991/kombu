## 1. Quantities in ingredient-parser

- [x] 1.1 Add `ShoppingQuantity.fromEntry(text, unit)`, where a number without unit text becomes an amount in `unit`. Make `fromEntry(text)` delegate with `null` (design D1). Write KDoc. Verify with JVM tests:
  - `750` in g;
  - `1,5` and `1.5` in kg;
  - `1 kg` with g given;
  - `2 Stück` with g given stays a count;
  - `1,5` with a count is unreadable;
  - `0,0005` in kg is unreadable;
  - `0` is unreadable.
- [x] 1.2 Add `ShoppingQuantity.convertedTo(unit)` for g ↔ kg and ml ↔ l (design D2). Write KDoc. Verify with JVM tests:
  - `500 g` → `0.5 kg`;
  - `0.33 l` → `330 ml`;
  - `7.5 kg` → `7500 g`;
  - `0.1 g` → `null`;
  - `1 l` → g gives `null`;
  - the same unit gives the same quantity.

## 2. The purchase history keeps the quantity

- [x] 2.1 Add the nullable `quantity` column to `PurchaseEntity`, let the triggers insert `NEW.quantity`, and add `quantity` to `Purchase` and its mapping (design D3). Verify in `PurchaseHistoryTest`:
  - a local tick-off with `1 l` records `1 l`;
  - a tick-off without quantity records none;
  - the server echo of a tick-off adds no row and keeps the first quantity;
  - a downloaded done item records its quantity.
- [x] 2.2 Add `MIGRATION_10_11`: add the column, fill it from matching done tasks, re-create the triggers, raise the database version to 11, register the migration and commit the exported schema `11.json` (design D3). Verify with a `MigrationTestHelper` test:
  - a row whose done task matches gets its quantity;
  - a row whose task was reopened stays empty;
  - a tick-off after the migration records its quantity.

## 3. Typing and converting in the details

- [x] 3.1 `ItemDetailsEditor.type()` reads with `fromEntry(text, untypedUnit)` (design D1). Verify in `ItemDetailsLogicTest`:
  - `7`, `75`, `750` in g;
  - `1,5` in kg;
  - `1 kg` typed over g;
  - unreadable text brings back the quantity from before typing.
- [x] 3.2 `ItemDetailsEditor.chooseUnit()` converts first and then applies the step rule, with `between` for a converted value without step (design D2). Verify:
  - `500 g` → kg is `0.5 kg` at the step;
  - `125 g` → kg is `0.125 kg` at its own position before `0.25`;
  - `0.1 g` → kg clears;
  - `2` → package keeps `2`;
  - `1.5 l` → g clears.

## 4. The most likely quantity and the suggestion

- [x] 4.1 Add `likelyQuantities(purchases, now, collator)` in `NewItems.kt` and keep its result in the shopping UI state, computed with `pastItems` (design D4). Verify with JVM tests:
  - usual beats once;
  - recent beats old;
  - a tie goes to the latest;
  - unreadable and missing quantities do not count;
  - `milch` and `Milch` are one name;
  - `1 l` and `1000 ml` count apart.
- [x] 4.2 Give `ItemDetailsEditor` the field `suggested`, set by `open()` only without a quantity, and `suggesting`.
  - `position` follows the suggestion while suggesting.
  - `slide()` clears it.
  - `chooseUnit()` drops it.
  - Typing hides it.
  - `save`/`restore` use 11 entries, and older saves restore without a suggestion.
  - `presetUnit()` takes the suggestion's unit after the item's own (design D5).

  Verify in `ItemDetailsLogicTest`:
  - `values` never holds the suggestion;
  - each of the transitions above;
  - restoring 9-, 10- and 11-entry saves;
  - a suggestion without step gets its own position.
- [x] 4.3 Draw the suggestion faded: `QuantityWheel` gains `faded`, `QuantitySection` chooses on the first tap while suggesting, and the screen reader hears "No quantity, suggested: …" (design D6). Add `shopping_quantity_suggested` in English and German. Verify with Robolectric Compose tests in `QuantityTest` and `QuantityGermanTest`:
  - `Milch` opens at a faded `1 l` with the heading "no quantity";
  - a tap chooses `1 l`, and the next tap opens the units;
  - a turn one step up stores `1.5 l`;
  - closing after choosing only a category stores no quantity;
  - turning to the first position stays there;
  - the next tap after taking `500 g` opens the units, and kg converts it to `0.5 kg`;
  - the German state description.
- [x] 4.4 Pass the suggestion from `ShoppingListScreen.Details` to `ItemDetailsSheet` and `ItemDetailsEditor.open`. Verify with a Robolectric test from the list: a `Milch` ticked off with `1 l`, added again and opened, rests at the faded `1`.

## 5. Checks

- [x] 5.1 Run `./gradlew build` (tests, coverage thresholds, detekt, ktlint, Android Lint, warnings as errors) and check that it is green, then that CI is green on the pushed commit.
- [ ] 5.2 Check on the phone with the maintainer:
  - typing `750` in grams;
  - grams to kilograms and back;
  - the faded suggestion after a few purchases;
  - the tap, the turn, and closing without choosing;
  - TalkBack on a suggestion.

  Note the results in this task, then answer issue #7.

## 6. Review fixes

- [x] 6.1 From the review at level high over `v0.2.0-dev.25..61dfcbb` with nits: a suggestion that is no step has its own position only while the wheel rests at it, so turning away leaves no position behind that the item never had; a turn to that position keeps it (spec "Suggested quantity"). Verify with `ItemDetailsEditorTest`, and `./gradlew build` is green.

## Workflow follow-up

- Review the change at level high before the next dev tag, as AGENTS.md requires.
- Archive `smarter-quantities` after the maintainer's approval, syncing the delta of `shopping-list`.
- Update the status doc "Kombu – Projektstatus".
