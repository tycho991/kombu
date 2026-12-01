# Proposal

## Why

Kombu holds the household's recipes and a shared shopping list, but the two do not meet yet. To shop for a recipe, the user has to type every ingredient into the list by hand, which is the most common reason to open the list at all. Taking the ingredients over from the recipe view, scaled to the servings and without what the household always has, closes this gap. It also builds on the recent shopping work: quantities that add up, reopening items bought before, and categories from the catalog.

## What Changes

- The recipe view gets an action "Add to shopping list". It opens a sheet:
  - The sheet lists the recipe's ingredients with checkboxes.
  - Quantities are scaled to the servings the view shows.
  - Above the ingredients is a chooser of the writable shopping lists. The last used list is preset.
  - Headings and empty lines are left out. Ingredients of the same name are merged into one row.
- Quantities are taken over only where they make sense for shopping:
  - Grams, kilograms, millilitres, litres, packages, cans, bunches and counted items carry their quantity. Centilitres become millilitres.
  - Counts and packages are rounded up to whole numbers, so `½ Limette` becomes 1.
  - A range takes its upper bound.
  - Kitchen measures (tablespoon, teaspoon, pinch, cup, clove, slice …), imperial units and lines without a quantity come with the name only.
- An ingredient that is already open on the chosen list is marked in the sheet with its current quantity. If it is selected:
  - When both quantities add up, the open item gets the sum.
  - Otherwise the open item stays as it is.
  - A done item of the same name is opened again, as when typing the name. A new item gets its category as when typing.
- Water is always left out. Pantry staples (salt, pepper, oil, sugar, vinegar …) are listed but not selected.
  - The starter catalogs mark both kinds per language.
  - The catalog file format gets two line markers for this.
  - The water item is split from mineral water, so that sparkling water in a recipe still counts.
- After adding, a message says how many ingredients went to which list. It offers to open that list.
- The rules for adding an item move out of the shopping list's view model into a shared part of the app. Typing an item and adding a recipe then use the same rules for reopening and categories.

## Capabilities

### New Capabilities

- `recipe-shopping`: putting the ingredients of a recipe on a shopping list. This covers the action in the recipe view, the sheet with selection, list chooser and servings, the handling of items already on the list, and the message afterwards.

### Modified Capabilities

- `ingredient-parsing`: a new requirement for the shopping form of an ingredient line, a name and a quantity to buy as described above, in the pure parser module.
- `shopping-catalog`: a new requirement for pantry staples and items left out of recipes. This covers how the catalog marks them and how a name is matched against them.

## Impact

- **Parser:** `ingredient-parser` gets a public `ShoppingIngredient` with KDoc and tests. It reuses the internal note splitter for lines without quantity.
- **Catalog:**
  - `shopping-catalog` gets item marks, parsed from the catalog files, with tests.
  - Both starter catalogs (`de.txt`, `en.txt`) get the marks and the split water item.
  - A few entries are added so that names like rose water are not taken for water.
- **App:**
  - A new sheet and view model for the recipe view.
  - A shared helper that creates or reopens items, used by both the shopping list and the sheet.
  - The recipe view's actions get the new entry, with the area switch for opening the list.
  - New string resources in English and German.
- **Data:** none beyond what `TaskRepository` and `ShoppingPreferences` already offer. There is no database migration.
- **Dependencies:** none. No Google Play Services.
- **Quality gates:** unchanged. The coverage thresholds of the pure modules (90/80) and the app (70) stay as they are.
- **Fixed decisions and rules this relies on:**
  - Shopping lists are shared CalDAV task lists (VTODO). New and reopened items are written as the shopping list already writes them, so other clients read them unchanged (R1).
  - Nothing is overwritten silently (R2). The user sees and chooses every ingredient before it is added. An item already open only gains a quantity that adds up, and is otherwise left alone.
  - Starter catalogs and all texts are per language, through string resources (R5).
  - The parser stays a pure Kotlin module.
  - Everything works offline. The sync uploads later, as for typed items.

### Out of scope

- Editing the name or quantity of an ingredient in the sheet. The user edits the item on the list afterwards.
- Remembering what the household has in stock, or learning pantry staples from what the user deselects.
- Linking an item to the recipe it came from, for example in the item's note.
- Adding several recipes at once, or recipes from a meal plan (the meal plan is not built yet).
- Unit conversion beyond centilitres to millilitres, such as tablespoons to grams or ounces to grams.
- Taking over ingredients from cooking mode. The action lives in the recipe view only.
