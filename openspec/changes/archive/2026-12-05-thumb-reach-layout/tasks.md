# Tasks

## 1. Short navigation bar

- [x] 1.1 Switch `AreaBar` to `ShortNavigationBar` and `ShortNavigationBarItem`, and give it the test tag `AREA_BAR_TAG` (design D1). Verify with a Robolectric test:
  - the bar's height without insets is at most 64 dp;
  - "Recipes", "Plan" and "Shopping" are shown with their symbols, and "Shopping" is selected on the shopping list (spec scenario "A short bar").

  The existing area tests ("Back to the shopping list", "Back to the plan", "Cooking without the bar") stay green.

## 2. Histories in `data`

- [x] 2.1 Add the entities `purchase` and `recipe_use`, their DAOs and `PurchaseTriggers` (design D4, D5). Add `MIGRATION_5_6`, which creates both tables and the triggers and seeds `purchase` from the done tasks; add the `onCreate` callback for new installs; export `6.json`. Note in the KDoc of `TaskEntity` that a migration recreating `tasks` must create the triggers again. Verify with `MigrationTestHelper`:
  - the purchases are seeded from done tasks;
  - recipes, task lists, tasks with pending changes, and meals survive;
  - the triggers exist after the migration.
- [x] 2.2 Verify the triggers with Robolectric tests on an in-memory database (spec "Purchase history"):
  - a local tick-off adds one row ("Own and household tick-offs");
  - the same `completedAt` written again, as by the server echo, adds none ("Counted once");
  - reopen and tick off again adds a second row ("Bought again");
  - a downloaded done task adds a row;
  - rows older than a year are dropped when the database opens, and a date ahead from another client erases nothing;
  - stopping to use a list and logout remove the rows.

  Expose the purchases of a list as a `Flow` from the task repository.
- [x] 2.3 Add `RecipeRepository.recordCooking(localId, at)`, which also drops every start older than a year, and expose the starts per recipe as a `Flow` (design D5). Verify with tests: a start adds a row ("Cooking counts"), deleting the recipe removes its rows, and logout leaves none.

## 3. Ranking

- [x] 3.1 Change `PastItem` to `(name, weight, lastBoughtAt)`, and make `Suggestions.rank` order the household's names by weight, then last purchase (design D6). Update the KDoc. Verify with `SuggestionsTest` adapted to weights:
  - the larger weight first;
  - ties by last purchase;
  - catalog fill-up, open names left out, a word of the name, the empty query.

  `./gradlew :shopping-catalog:check` stays green with its coverage thresholds.
- [x] 3.2 Add `likelihood(times, now)` (design D6) and `recipeSuggestions(query, recipes, weights)` (design D6). Verify with JVM tests:
  - for `likelihood`: six purchases in six weeks beat one yesterday ("Often beats once"); a date ahead counts by its distance; empty gives 0;
  - for `recipeSuggestions`: word match with accents ("Matching a word"), order by weight then name, at most eight.

## 4. Shopping: field and suggestions at the bottom

- [x] 4.1 Add `SuggestionList` (design D3), with the new string `recipes_suggestions` in `values/` and `values-de/` and the existing `shopping_suggestions`. Move the shopping field into the `bottomBar` of the shopping `Scaffold`, with the list above it and `imePadding()`, and take the `imePadding()` off the content column (design D2). Remove `SuggestionRow`. Verify with Robolectric tests:
  - the field is below the last item and above the area bar, and the title is above the first item ("Field at the bottom"). This replaces `theFieldFollowsTheTitleAboveTheItems`;
  - focusing the field shows the list directly above the field ("Tapping into the field");
  - closing it and tapping an item hides the list ("Leaving the field").
- [x] 4.2 Feed the suggestions from the purchase history (design D6, D7). The view model groups the purchases of the open list by name, ignoring case, computes weight and last purchase, and passes them to `Suggestions.rank`; each row gets the category symbol from `categoryFor`. Update the KDoc that names "Recently bought" or the chip row. Verify with Robolectric tests:
  - the spec scenarios "Often beats once", "Open items are left out", "History first", "Open items are not suggested" and "A word of the name";
  - "With a quantity" of "Choosing a suggestion";
  - "Milk again" and "Reopened with a quantity", which stay green.
- [x] 4.3 Rewrite the suggestion tests that expect chips below a top field: `ShoppingSuggestionsTest`, `ShoppingSuggestionsGermanTest`, and the helpers in `ShoppingTestBase`. Read the list above the field instead, and keep their tests of categories, store order and reopening. Verify with `./gradlew :app:testDebugUnitTest`: every scenario of "Categories for new items" and "Adding an item bought before" is still covered.

## 5. Recipes: search and suggestions at the bottom

- [x] 5.1 Move `SearchField` into the `bottomBar` of the recipe list's `Scaffold` with `SuggestionList` above it and `imePadding()`, and keep `FilterRow` first in the content (design D2). Verify with a Robolectric test:
  - the search field is below the last visible recipe and above the area bar;
  - the filter row is below the title;
  - "New recipe" is above the search field ("Search at the bottom").

  The existing search and filter tests stay green.
- [x] 5.2 Record the cooking start in `CookingViewModel`, once per opened cooking mode (design D5). Feed the recipe suggestions from the meals and the cooking history through `likelihood` and `recipeSuggestions`. A tapped suggestion opens the recipe and clears the focus (design D7). Verify with Robolectric tests:
  - the spec scenarios "Planned and cooked first", "Nothing likely yet", "Matching a word" and "Opening from a suggestion";
  - a rotation in the cooking mode records no second start.

## 6. Whole build and device

- [x] 6.1 Run `./gradlew build`. Verify that all tests, coverage, detekt with formatting and Android Lint pass without a new baseline or suppression, and that CI is green on `dev`.
- [ ] 6.2 Device check on the Pixel with the debug build, with the maintainer's OK before taking over the screen:
  - the bar is short, with icon and name;
  - on the shopping list, the field is above the bar. Tapping it shows the most likely items above it, from the real list's history; typing narrows them; the field and the list sit directly above the keyboard, and the list's end and "Done" can still be scrolled to ("Above the keyboard");
  - on the recipe list, the search is above the bar and above the keyboard. It suggests planned recipes, and tapping one opens it ("Searching above the keyboard");
  - "New recipe" above the search field.
  - Skipped: archived without this device check on the maintainer's decision (2026-12-05); open findings from a later check on the phone become a new change.
  - Checked afterwards on 2026-12-05 on the Pixel 8 with the release `v0.2.0-dev.9` (see task 4.3 of unified-input-bar): the short bar with icons and names; the shopping field with likely items from the real history; the end of the list and "Done" reachable; the recipe search with the planned recipe as suggestion, narrowing while typing, and "New recipe" above it, not covering results. Found: the bars stood far above the keyboard while it opened (window panning), fixed with `adjustResize`. Not tried: opening a recipe from a suggestion.

  If the FAB covers the results while searching, hide it while the search field has focus (design, risks) and repeat the check. Verify with screenshots, which are not committed.

## Workflow follow-up

- Code review at level high, then archive with `/openspec-archive-change thumb-reach-layout`.
- After the archive, check the purpose of `openspec/specs/shopping-catalog/spec.md`. It says the catalog is used "to suggest items the household has not bought yet", which still holds; adjust it only if the wording no longer fits.
- Update the status doc "Kombu – Projektstatus".
