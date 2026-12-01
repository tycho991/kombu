# Tasks

## 1. Shopping form in the parser (`ingredient-parser`)

- [x] 1.1 Add `ShoppingIngredient` with `of(line, factor)` (design D1), with KDoc for every public declaration:
  - share the mapping from parser units to shopping units with `ShoppingQuantity.fromInput`;
  - add an internal ceiling on `Rational`;
  - use `NoteSplitter` for lines without quantity.

  Verify with `ShoppingIngredientTest`:
  - the scenarios of "Shopping form of an ingredient line" and "Quantities to buy";
  - every unit class, rounding up of counts, packages, grams and kilograms (three decimals), factors 1, 3/2 and 1/3;
  - approximate quantities, and `1 Prise(n)`;
  - `ShoppingQuantityTest` still passes unchanged.

  Keep the module at 90 % lines and 80 % branches.

## 2. Item marks in the catalog (`shopping-catalog`)

- [x] 2.1 Parse the markers `* ` and `- ` into `CatalogItem.mark`. Add `ShoppingCatalog.markOf` and `ItemMarks` (design D2), with KDoc, and document the markers in the header of both catalog files. Verify with JVM tests on the fixture file:
  - the markers parse, and a marker without spellings is a load error;
  - lookup by whole name and by ends, the longest first;
  - an unmarked longer match wins over a marked shorter one;
  - earlier words and compounds do not count;
  - `ItemMarks` across both languages.
- [x] 2.2 Mark the staples and water in `de.txt` and `en.txt`, and split water from mineral water. Add the items for rose water and coconut water in both languages (design D2). Verify with `CatalogFilesTest`:
  - the scenarios "Staples", "Water and mineral water", "Compound words" and "Other language";
  - both files still load with every group;
  - the suggestion and group tests of shopping-suggestions still pass.

  Keep the module at 90 % lines and 80 % branches.

## 3. Shared adding (`app`)

- [x] 3.1 Extract `ItemAdder` with `add` from `ShoppingListViewModel.add` (design D3), and use it there, leaving the pointing-out of open duplicates in the view model. Verify that every existing shopping list, quantity and suggestion test passes unchanged.
- [x] 3.2 Add `ItemAdder.addAll` (design D3). Verify with Robolectric and Room:
  - an open item gets the sum when both quantities add up, and stays unchanged without a quantity or with one that does not add up;
  - a done item is reopened with the row's quantity, the latest of two;
  - a new item gets its category from the household or the catalog;
  - no second open item is created;
  - the count it returns.

## 4. Sheet in the recipe view (`app`)

- [x] 4.1 Add `recipeRows` (design D4) and `ShoppingCatalogs.marks()`. Verify with a plain JUnit test:
  - "Rows for a dough", and "Same name, quantities that do not add up";
  - water left out, and staples marked;
  - merging ignores case and keeps the first spelling;
  - headings are dropped.
- [x] 4.2 Add `RecipeShoppingViewModel` and the sheet (design D5), and the top bar action in the recipe view (design D6). Put every new text in string resources in English and German: the action's content description, the servings line, the hints "already on the list" and "pantry staple", the notice without a writable list, and the add button. Verify with Robolectric Compose tests:
  - "Opening the sheet", "Recipe without ingredients";
  - "Another list", "Only a read-only list";
  - "Flour adds up", "Nothing to add up", "Bought before", "Deselected";
  - that the add button is disabled with nothing selected.
- [x] 4.3 Show the message after adding, with a plurals resource in English and German, and the action that opens the list (design D6). Verify with Robolectric Compose tests:
  - "Message";
  - that the shopping list opens the chosen list;
  - "Offline": the items are stored at once and `afterLocalChange()` is called once per add.

  Check that lint finds no hard-coded text and no unused resource. Update the README's feature list and status.

## 5. Verification

- [ ] 5.1 Run `./gradlew build` and `openspec validate recipe-shopping --strict`, push, and confirm that CI is green.
- [ ] 5.2 Show the user the marked staples and the water entries of the German catalog for review, together with shopping-suggestions 4.3, and apply their corrections.
- [ ] 5.3 Install the debug build on the user's phone (only on their request), and add a real recipe to the list there.

## Workflow follow-up

- Update the status doc after the change is implemented.
- Archive the change after the user's approval, syncing the specs: `recipe-shopping` is new, `ingredient-parsing` gets two ADDED requirements, and `shopping-catalog` gets one.
