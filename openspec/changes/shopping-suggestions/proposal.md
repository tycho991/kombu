# Proposal

## Why

The shopping list makes the user type every item and choose every category by hand. Most of what a household buys, it has bought before, and the old shopping-list app suggested it from the first letter and sorted it into aisles by itself. Suggestions and history are one of the required functions of the shopping list (decision D13). Without them, the household keeps one foot in the old app. The open questions O13 (history) and O14 (catalog) are decided:

- O13: the history comes from the ticked-off items in the shared list, so it is shared by the whole household;
- O14: Kombu brings its own starter catalog in German and English, which learns from use.

## What Changes

- **Suggestions while typing:** from the first letter, a row of suggestions above the input field shows matching items. The household's history comes first, with the item bought last at the front. Items from the starter catalog that the household has not bought yet follow. Tapping a suggestion adds it, together with a quantity typed in front (`2 Mi` → tap `Milch` → `Milch` with 2).
- **Recently bought:** when the empty input field is focused, the row shows the items bought last. There is no separate history screen (the user's decision).
- **Adding an item bought before reopens it:** when the user adds a name that is among the list's done items, Kombu opens that item again instead of creating a new one. It keeps its name and category, and gets the typed quantity or none. The list on the server therefore holds one task per item and does not grow with every trip, so Kombu never needs to delete old done items (the user's decision). What is lost is the date of earlier purchases; only the last one is known.
- **Categories by themselves:** a new item gets its category from an item of the same name in one of the chosen lists, else from the starter catalog of the app language, else none. A category the user sets stays on the item and returns with it when it is reopened, which is how the catalog learns. It is shared through the server, like the item.
- **Starter catalog:** Kombu brings its own catalog for German and English, written for Kombu (R6). It holds about 250 common items per language, each with a group such as "Fruit & vegetables" or "Cold shelf". The app language chooses the catalog: German for German, English otherwise.
- **Groups in store order:** the groups of the shopping list follow a typical walk through a supermarket (fruit and vegetables first, frozen food and household goods near the end). Own categories follow alphabetically, and items without category stay last (the user's decision). The order of a specific store comes later, with store detection (O20–O22).

Out of scope:

- A separate history screen, purchase counts and statistics.
- Deleting or archiving old done items on the server. Reopening makes this unnecessary. Done items from before this change, or from other apps, stay as they are.
- Filling in categories of existing items in bulk. Only items that are added or reopened get a category (R2).
- The order of a specific store and store detection (O20–O22).
- Merging duplicates created at the same time on two devices (risk in shopping-list design).
- Recipe ingredients to the shopping list (next change).

Fixed decisions and design rules this relies on:

- Shopping lists are shared CalDAV task lists (VTODO). The history is the list's done tasks, which task-sync already keeps on the device; reopening is an ordinary change, uploaded with the existing conflict check.
- R1, Standard formats stay readable: a reopened item is an open VTODO with `STATUS:NEEDS-ACTION`, and the category is a plain `CATEGORIES` value that Nextcloud Tasks shows.
- R2, No change is lost silently: Kombu changes an existing item only when the user adds it, never in bulk. Reopening uses the existing merge and conflict handling.
- R4, Nothing personal: the catalog names products and aisles in general terms, no stores and no brands.
- R5, No user-visible text in code: the catalog is per language, as the design rule says for starter catalogs. All other new text comes from string resources in English and German.
- R6, Own identity: the catalog and its groups are written for Kombu and not taken from the old app.

## Capabilities

### New Capabilities

- `shopping-catalog`: the starter catalog per language, finding an item's group in it, and the typical order of the groups.

### Modified Capabilities

- `shopping-list`: suggestions while typing and recently bought items in the input field, reopening an item bought before, categories for new items, and groups in store order.

## Impact

- **New module `shopping-catalog`** (pure Kotlin, plugin `kombu.jvm.library`): the catalog files for German and English as JVM resources, loading them, finding a name's group, the group order, and ranking suggestions. Tested on the JVM with the module's coverage gate.
- **`data`:**
  - a `TaskEdit` that reopens an item with a new quantity and, where it has none, a category;
  - the items of all chosen lists through `TaskRepository.items`, as the source for learned categories.
  - No new column and no migration: the categories and done items are already stored.
- **`app`:**
  - `ShoppingListViewModel`: suggestions for the input text, adding by reopening, categories for new items;
  - `ItemGrouping`: groups in catalog order;
  - `ShoppingListScreen`: the suggestion row above the input field;
  - new string resources in English and German.
- **No new dependency.** The quality gates stay as they are; the new module gets the same thresholds as the other pure modules.
