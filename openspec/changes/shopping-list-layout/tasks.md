# Tasks

## 1. Catalog group of a category (`shopping-catalog`)

- [x] 1.1 Add `GroupOrder.group(category): CatalogGroup?` and derive `rank` from it (design D1), with KDoc. Verify with `GroupOrderTest`:
  - a German and an English group name;
  - a different case;
  - a category that names no group;
  - that `rank` gives the same order as before.

  Keep the module's coverage thresholds.

## 2. Category badge (`app`)

- [x] 2.1 Add `CategoryLook` and `categoryLook(category, order)` (design D2). Verify with a JVM test:
  - a catalog group in both languages;
  - `Kasse` and `kasse` giving the same letter and color index;
  - a category that is blank after trimming, and no category, giving `None`;
  - a category whose first character is not a letter;
  - a negative hash still giving an index inside the palette;
  - `order == null` giving `Letter`.
- [x] 2.2 Copy the fourteen Material Icons symbols of design D3 as vector drawables, each with the comment that names the icon and its Apache-2.0 license, and add `CategoryColors.kt` with the group colors. Verify that every color has a contrast of at least 3:1 against white with a JVM test over the palette, and that lint reports no unused resource.
- [x] 2.3 Add `CategoryBadge(look, done)`: a 36 dp circle with the symbol or letter, dimmed for done items, and the category name or `shopping_no_category` as its content description (design D2, D4). It is checked through the list tests of group 3.

## 3. Shopping list (`app`)

- [x] 3.1 Rebuild `ItemRow` as badge, name with markers, quantity at the end, conflict icon, checkbox (design D4), and drop the group headers and their count in `indexOf` (design D5). Rewrite the affected tests to find categories by content description. Verify:
  - "A catalog group", "A group name in the other language", "A category of the household" and "Without category";
  - "Groups" and "Store order", with no group name shown as text;
  - "Name first" and "A done item";
  - "Shown in the app language" and "Two packages" with the quantity to the right of the name (`QuantityTest`, `QuantityGermanTest`);
  - "Already on the list" still scrolls to the item it points out.
- [x] 3.2 Move the input field and the suggestions to the top (design D6): split `AddItemBar` into the field and the suggestion row, put both below `ShoppingTopBar`, drop the `bottomBar`, and give the content `imePadding`. Verify:
  - "Field at the top": the field is below the title and above the first item;
  - "Below the field": the suggestions are between the field and the items;
  - "Several items in a row" and the suggestion tests still pass;
  - "Shared read-only" shows no field.

  Reword `shopping_empty` in English and German, which still says to add the first item "below" ("unten"), so that it fits the field at the top.
- [x] 3.3 Check the list in German and English, in light and dark theme, with a Robolectric screenshot or on an emulator, and that the colors read in both themes. Check that lint finds no hard-coded text; add English and German resources for any new text. Update the README's feature list if it describes the list's look.

## 4. Sync status light and pulling down (`app`)

- [x] 4.1 Add `SyncLight` and `syncLight(running, problem, pending, attention)` (design D7). Verify with a JVM test:
  - "All synced", "Changes waiting", "Offline", "Conflict while offline" and "Sign in again";
  - every other `SyncProblem` giving red;
  - before the first sync giving green;
  - `running` keeping the state.
- [x] 4.2 Add `SyncStatusLight` with the four signs as Material Icons vector drawables (license comment as in 2.2), and the content descriptions as string resources in English and German (design D7). Verify the colors and signs through the list tests of 4.4 and 4.5, and that lint reports no hard-coded text.
- [x] 4.3 Add `SyncStatusSheet` with its extras slot (design D8), with any new string in English and German. It is checked through the tests of 4.4 and 4.5.
- [x] 4.4 Shopping list: remove `StatusLine`, put the light into `ShoppingTopBar`'s actions with the sheet, and wrap the items in `PullToRefreshBox` (design D9). Verify:
  - "Offline in the supermarket", "Back online" and "No status line" (spec shopping-list);
  - "Offline with pending changes", "Credentials rejected", "Running", "Pulling in the supermarket" and "Pulling without network" (spec sync-indicator);
  - pulling a read-only list and an empty list starts a sync.
- [x] 4.5 Recipe list: remove `SyncStatusBar`, `StartScreen`, `Route.SyncStatus` and its entry, put the light and the sheet with the recipe count and "Show N recipes" into the title bar, and wrap the list in `PullToRefreshBox` (design D8, D9). Move the tests of the bar and `StartScreen` to the light and the sheet. Verify:
  - "Everything synced", "Offline with pending changes", "Credentials rejected" and "Two conflicts" of "Sync status light";
  - "Two conflicts" of "Attention filter";
  - "Status after a sync" and "Status with a problem" of recipe-sync "Sync status", now shown in the sheet;
  - that lint reports no unused resource after the removal.
- [x] 4.6 Check both lists with the light in each state in German and English, in light and dark theme, alongside 3.3. Update the README if it describes the sync bar.

## 5. Verification

- [x] 5.1 Run `./gradlew build` and `openspec validate shopping-list-layout --strict`, push to `dev`, and confirm that CI is green.
- [ ] 5.2 Install the debug build on the maintainer's phone (only on their request) and check the list and the status light during one real shopping trip.

## Workflow follow-up

- Archive the change after the project's review requirements are satisfied.
