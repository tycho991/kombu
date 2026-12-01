# Design

## Context

See proposal.md for the motivation. The pieces this change connects already exist:

- **Parser:** `ingredient-parser` parses a line into `IngredientLine` (`Measured`, `Unmeasured`, `Heading`) and scales it with `scaledBy(factor)`. The `IngredientUnit` enum lists every unit the parser knows. `ShoppingQuantity` is the language-neutral quantity of a shopping item: a whole count, or an amount in a `ShoppingUnit` (g, kg, ml, l, package, can, bunch). It can add two quantities (`plus`, `null` when they do not add up). `fromInput` already maps parser units to shopping units for typed input. Splitting off notes is done by the internal `NoteSplitter`.
- **Recipe view:** `RecipeDetailViewModel` holds the servings the view shows (`Shown.servings`). `scalingFactor(stored, shown)` gives the factor. `RecipeDetailActions` carries the screen's callbacks.
- **Shopping list:** `ShoppingListViewModel.add` holds the rules for adding a typed name:
  - an open item of the same name is pointed out, with an offer to add the quantity;
  - the done item ticked off last is reopened with `TaskEdit.Reuse`;
  - otherwise a new item is created with a category from `newItemCategory` (household lists first, then the catalog);
  - every edit ends with `SyncControl.afterLocalChange()`.
- **Catalog:** `shopping-catalog` parses the catalog files (`[KEY] Name` headers, one item per line, spellings separated by `|`). It looks names up with `itemOf` and `groupOf`, in four steps: the whole name, the ends of the name, earlier words, German compounds. `GroupOrder` already combines the catalogs of every language. `ShoppingCatalogs` loads them once, off the main thread.
- **Lists:** `TaskListRepository.lists()` gives the chosen lists with `writable`. `ShoppingPreferences.lastListId` is the list opened last.

## Goals / Non-Goals

**Goals:**
- The rules that turn an ingredient line into a shopping name and quantity live in the pure parser module and are fully unit-tested.
- Pantry staples and water are data in the catalog files, not lists in code, so that they are per language (R5) and reviewable together with the catalog.
- Typing an item and adding a recipe share one implementation for reopening and categories, so that the two cannot drift apart.

**Non-Goals:**
- No new CalDAV shapes. Items are created, reopened and given quantities exactly as the shopping list already does, so no new interoperability check is needed.
- No changes to the database schema or to the sync.

## Decisions

### D1 Shopping form in the parser: `ShoppingIngredient`

The parser module gets `public data class ShoppingIngredient(val name: String, val quantity: ShoppingQuantity?)` with `ShoppingIngredient.of(line: IngredientLine, factor: Rational): ShoppingIngredient?`.

- **`Heading`:** gives `null`.
- **`Unmeasured`:** gives the name from `NoteSplitter.split(original)` without quantity. It is `null` when that name is empty.
- **`Measured`:** gives `name` and a quantity from `amount.max`, scaled by `factor`. Approximation words are ignored; a recipe's `ca. 200 g` still means 200 g to buy. The unit decides the quantity:
  - no unit or `PIECE` → a count, rounded up to a whole number;
  - `GRAM`, `MILLILITER` → rounded up to a whole number;
  - `KILOGRAM`, `LITER` → rounded up to three decimals (the stored form allows three);
  - `PACKAGE`, `PACKET` → `package`, `CAN`, `BUNCH` → rounded up to a whole number;
  - `CENTILITER` → millilitres (× 10), then as millilitres;
  - every other unit (spoons, cups, pinch, clove, slice, stick, box, imperial units, milligram) → no quantity.

  An empty `name` gives `null`.

The mapping table from parser units to shopping units moves from `ShoppingQuantity`'s private `UNITS` to an internal shared value, so that `fromInput` and `ShoppingIngredient` use the same one. Rounding up needs a ceiling on `Rational` to a given denominator. It is added as an internal function next to `Rational`.

*Alternatives:* putting this into the app was rejected, because it is parsing logic and the project keeps such logic in pure, tested modules. Rounding to the nearest value instead of up was rejected, because buying 0 limes for `⅓ Limette` is wrong. Keeping the quantity of kitchen measures as text (`2 EL`) was rejected by the user's decision: the stored quantity stays language-neutral and summable.

### D2 Item marks in the catalog files

An item line may start with a marker followed by a space:

- `* ` marks a pantry staple (`ItemMark.PANTRY`);
- `- ` marks an item left out of recipes (`ItemMark.LEFT_OUT`).

`CatalogItem` gets `mark: ItemMark?`. The parser of the catalog files rejects a marker without spellings. Lines without a marker parse as before, so the format change is backward compatible.

`ShoppingCatalog.markOf(name): ItemMark?` uses only the first two lookup steps of `itemOf`: the whole name, then its ends, the longest first. The first item found decides, marked or not. Earlier words and compounds do not count. Otherwise `Zuckerschoten` would be sugar and `Mineralwasser` would be water. An `ItemMarks(catalogs)` combines every language's catalog, like `GroupOrder`, and returns the first mark any of them gives. A German household's English recipe then still leaves out `water` and deselects `salt`. `ShoppingCatalogs` gets `marks()`, cached like `order()`.

**Catalog content:**
- In German, `Wasser` gets a line of its own with `- ` in Drinks. `Mineralwasser | Sprudel | Sprudelwasser` stay a separate, unmarked item.
- `* ` goes on Salz (with `Meersalz`), Pfeffer, Öl, Olivenöl, Zucker and Essig.
- The English catalog does the same: `- Water`; `Mineral water | Sparkling water`; and staples on Salt (with `Sea salt`), Black pepper, Oil, Olive oil, Sugar and Vinegar.
- New unmarked items keep common names from being taken for water: `Rosenwasser | Rose water` in Staples, and `Kokoswasser | Coconut water` in Drinks, in both languages.
- The user reviews the marks together with the open catalog review.

*Alternatives:* a hard-coded list of staples in the app was rejected because of R5. A separate staples file was rejected, because the staples are catalog items anyway and would have to repeat their spellings. Using the full `itemOf` matching was rejected because of compounds (see above).

### D3 One shared helper for adding items: `ItemAdder`

The rules for reopening and new items move from `ShoppingListViewModel.add` into an internal class `ItemAdder(tasks, catalogs, language, collator)` in `ui/shopping`. It has two functions:

- **`suspend fun add(list, name, quantity)`** reads the list's items. It reopens the done item ticked off last with `TaskEdit.Reuse`, filling the category only if empty, or creates a new item with `newItemCategory`. `ShoppingListViewModel.add` keeps pointing out open duplicates and offering the addition itself, then calls `add` for the rest.
- **`suspend fun addAll(list, entries: List<ShoppingIngredient>)`** reads the list's items and every list's items once, at the time of adding (not from the sheet's state, so that a change from a sync in between counts). For each entry:
  - if it is open on the list, it gets `TaskEdit.SetQuantity(sum)` when both quantities exist and add up, and stays unchanged otherwise;
  - if it is done on the list, it is reopened as in `add`;
  - otherwise it is created as in `add`.

  It returns how many entries it put on the list.

The caller triggers `sync.afterLocalChange()` once after the whole batch.

A recipe ingredient without a quantity does not add "one piece" to an open item, unlike typing a name (spec shopping-list "Adding to an item already on the list"). `2 EL Olivenöl` should not turn an open `Olivenöl` into two bottles. This difference is deliberate and specified in recipe-shopping.

*Alternatives:* a second copy of the rules in the recipe sheet was rejected, because the two would drift apart. Moving the rules into `data` was rejected: they need the catalogs and the collator, which belong to the app layer, and `TaskRepository` already offers the primitive edits.

### D4 Rows of the sheet: `recipeRows`

An internal pure function `recipeRows(lines, factor, marks, collator): List<RecipeRow>` in the app turns the recipe's ingredient lines into the sheet's rows:

1. It maps each line through `IngredientParser.parse` and `ShoppingIngredient.of`.
2. It drops `null` results and names marked `LEFT_OUT`.
3. It merges rows whose names are equal under the collator (primary strength, as everywhere in the shopping list). The first spelling wins. The quantity is the fold of `plus` when every row has one, and `null` when any row lacks one or two do not add up.
4. It marks rows of pantry staples (`staple = true`) so that they start deselected.

The function has no Android dependencies, so it is tested on the JVM without Robolectric.

### D5 Sheet and view model: `RecipeShoppingViewModel`

A new `RecipeShoppingViewModel(tasks, taskLists, preferences, sync, catalogs, locale)` lives in the recipe detail entry, next to `RecipeDetailViewModel`. It is a separate view model so that the detail view model keeps its size and its dependencies.

- **State:**
  - the writable chosen lists, and the chosen list: preset to `lastListId` when that list is writable, else the first writable one;
  - the rows and the selected row keys;
  - the open items of the chosen list, observed, for the "already on the list" mark;
  - the servings.
- **`open(lines, factor, servings)`** builds the rows and selects every row except staples.
- **`choose(listId)`** and **`toggle(key)`** change the chosen list and the selection.
- **`add()`** sets the chosen list as the one opened last, runs `ItemAdder.addAll`, triggers the sync, and emits a one-time result: the count and the list's name.

The sheet is a `ModalBottomSheet`:

- a line for the servings, when the recipe states them;
- the list chooser as a row of filter chips, or a notice when there is no writable list;
- the rows, each with a checkbox, name and quantity. The quantity is formatted with the existing `QuantityText` helpers.
- a row already on the list gets the hint "already on the list" with that item's quantity; a staple gets the hint "pantry staple";
- an add button with the number of selected rows, disabled at zero.

### D6 Entry point and message

The recipe view shows an "Add to shopping list" action in its top bar when the recipe has ingredient lines. It uses the existing vector drawable `ic_shopping_cart`, with a content description from string resources.

After adding, the detail screen's snackbar says "5 ingredients put on „Einkauf“". The count uses a plurals resource. The action "Open" sets the shopping area as the last area and switches the back stack to `Route.ShoppingList`, as the area bar does. The shopping list then opens the chosen list, because `add()` made it the one opened last.

### D7 Offline behaviour and failure modes

Everything runs on the local database. The sheet works without network and adding stores the items at once. The existing task sync uploads them later. It handles a server refusal (read-only list: marked as not uploaded) and conflicts (another member changed the same item: the existing conflict flow) exactly as for typed items.

- If the chosen list stops being writable or chosen while the sheet is open, the chooser falls back to the next writable list, or shows the notice.
- If the catalogs are not loaded yet, which only happens briefly at the first start, rows get no marks.
- New items get no catalog category, as when typing.

## Risks / Trade-offs

- **English "pepper" is ambiguous.** In the English catalog `Pepper` is a spelling of bell peppers. So `salt and pepper` finds the unmarked bell pepper and is not deselected. Only `black pepper` is a staple. → Accepted. The user deselects it, and the catalog review can refine the spellings.
- **The "first match decides" lookup misses staples written as compounds.** `Meersalz` is only found when it is a spelling, and other compounds such as `Rohrzucker` are not found at all. → Common forms are added as spellings. A missed staple only means one more box to untick.
- **Rounding up overstates small fractions.** `⅓ Zwiebel` becomes 1 onion. → Intended: you cannot buy a third of an onion.
- **Merged rows lose their quantity when the units differ.** `100 g Butter` and `2 EL Butter` give `Butter` without quantity. → Honest rather than wrong. The user can set the quantity on the list.
- **Moving the add rules out of `ShoppingListViewModel` could change typing behaviour.** → The existing shopping list tests (including suggestions and reopening) must pass unchanged after the extraction, in its own task group before the sheet is built.

## Migration Plan

- No data migration.
- The catalog format change is backward compatible.
- Rollback means reverting the commits. Items already added stay ordinary shopping items.

## Test strategy

- **`ingredient-parser`** (JVM, threshold 90/80): `ShoppingIngredientTest` covers every unit class, rounding (counts, grams, kilograms to three decimals), ranges, centilitres, approximate quantities, notes, unmeasured lines, headings and empty names, at factors 1, 3/2 and 1/3. The scenarios of the ingredient-parsing delta are tests.
- **`shopping-catalog`** (JVM, threshold 90/80):
  - parsing the markers, and rejecting a marker without spellings;
  - `markOf` with whole names, ends, compounds and an unmarked longer match;
  - `ItemMarks` across languages;
  - `CatalogFilesTest` checks that the real files mark the staples and water named in D2, and that the scenarios of the shopping-catalog delta hold.
- **`app`** (threshold 70):
  - a plain JUnit test of `recipeRows`: merging, water, staples, quantities that do not add up;
  - Robolectric Compose tests of the sheet in English and German, for the recipe-shopping scenarios: rows, list chooser, read-only only, already on the list, reopening, deselected rows, the message and opening the list;
  - the existing shopping list tests guard the extraction of `ItemAdder`.
- **No Docker check.** Items are written through the existing `TaskRepository` edits, which the earlier changes already checked against Nextcloud Tasks.
- **Device check.** A check on the user's phone is a task, done only on the user's request.
