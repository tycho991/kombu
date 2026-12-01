# Tasks

## 1. Catalog module (`shopping-catalog`)

- [x] 1.1 Create the module `:shopping-catalog` with the plugin `kombu.jvm.library`. Add `CatalogGroup`, `CatalogLanguage`, `CatalogItem`, `ShoppingCatalog` with `load`, `groupName` and `groupOf`, and `GroupOrder` (design D1–D3), with KDoc for every public declaration. Include the module in `settings.gradle.kts` and in the coverage report, and mention it in the README's module list if there is one. Verify with JVM tests using a small fixture file:
  - the file format;
  - every load error (unknown key, missing group, a spelling twice, an empty item);
  - the three matching steps, and that the compound rule applies to German only;
  - the group order across both languages ("Order of the groups", "A group name in the other language").
- [x] 1.2 Write the catalog files `catalog/de.txt` and `catalog/en.txt` with about 250 general items each, in all thirteen groups, without brands or stores (design D2, R4, R6). Verify with JVM tests over the real files:
  - both load, and each has at least 200 items;
  - "German app language", "Another app language", "The groups";
  - "Exact spelling", "A word of the name", "Unknown name".
- [x] 1.3 Add `Suggestions.rank` and `PastItem` (design D4), with KDoc. Verify "History first", "Open items are not suggested", "A word of the name", the empty query of "Recently bought", deduplication between the history and the catalog, items without `completedAt`, and the limit. Keep the module at 90 % lines and 80 % branches.

## 2. Data (`data`)

- [x] 2.1 Add `TaskEdit.Reuse` (design D5). Verify with Robolectric and Room:
  - a done task is reopened with a new quantity, or with none;
  - an empty category is filled and an existing one is kept;
  - it is one local change;
  - read-only lists and conflicts refuse it.
- [x] 2.2 Add `TaskViewDao.visibleInAll()` and the items of every list through `TaskRepository.items(null)` (design D6), with no schema change. Verify that items of several lists come back, and that deleted and unreadable tasks are left out.

## 3. Shopping list (`app`)

- [x] 3.1 Sort the groups in catalog order (design D7). Verify "Groups", "Store order" and "Item added elsewhere" in English and German.
- [x] 3.2 Load the catalog in the app container for the app language, and give new and reopened items their category (design D6). Verify "From the catalog", "Learned by the household", "Unknown item" and "Existing items stay".
- [x] 3.3 Reopen a done item when its name is added again (design D5). Verify "Milk again", "Reopened with a quantity", that the latest of two done items is reopened, and that "Already on the list" still points out an open item. Every edit calls `afterLocalChange()`.
- [x] 3.4 Show the suggestion row above the input field and add a chosen suggestion (design D8), with any new text, such as the content description of the row, as string resources in English and German. Verify:
  - "History first", "Open items are not suggested", "A word of the name";
  - "With a quantity", "Before typing";
  - that the row disappears when the field loses focus;
  - the German texts.

  Check that lint finds no hard-coded text and no unused resource. Update the README's feature list.

## 4. Verification

- [x] 4.1 Run `./gradlew build` and `openspec validate shopping-suggestions --strict`, push, and confirm that CI is green.
- [x] 4.2 Check against a throwaway Nextcloud 31 with the Tasks app in Docker (design Test strategy):
  - write a done task with a category as Kombu writes it, then reopen it the way `TaskEdit.Reuse` does and upload it with Kombu's CalDAV client;
  - check in the Tasks web app that it shows as open with its category, and over CalDAV that its other properties are unchanged.

  Record the result without server details, and remove the container and its data.
  - Result (Nextcloud 31 with Tasks 0.18.1 in Docker, reached on localhost only; one throwaway account): a done task as another app writes it, with `CATEGORIES:Kühlregal`, `X-KOMBU-QUANTITY:2`, `PRIORITY:1` and `X-OTHER-APP`, was read with Kombu's CalDAV client, reopened as `TaskEdit.Reuse` does without a typed quantity, and written back with `If-Match`. Read back, it had `STATUS:NEEDS-ACTION`, `PERCENT-COMPLETE:0`, no `COMPLETED` and no `X-KOMBU-QUANTITY`, and the summary, the category, `PRIORITY` and `X-OTHER-APP` unchanged. The Tasks web app showed `Milch` as open with the tag `Kühlregal`.
  - The container, its volume, the image, the password file, the browser script and the temporary test were removed afterwards.
- [ ] 4.3 Show the German catalog to the user for review, and apply their corrections.
- [x] 4.4 Install the debug build on the user's phone (only on their request) for a week of real shopping with suggestions.
  - Result: the user installed the debug build of 6c2baf9 on their phone on 2026-12-01 and reports that suggestions and the store order work well. The week of real shopping continues together with shopping-list 4.3.

## Workflow follow-up

- Update the status doc after the change is implemented.
