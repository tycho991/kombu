# Design

## Context

See proposal.md for why. The state this design builds on:

- **`data`:**
  - The `tasks` table holds every task of the chosen lists, done ones too, with the extracted columns `summary`, `categories`, `completed`, `completedAt` and `quantity`. The history is therefore already on the device.
  - `TaskViewDao.visible(listId)` gives a list's readable, not deleted tasks. `TaskRepository.items(listId)` maps them to `ShoppingItem`.
  - `TaskRepository.create` makes a new VTODO. `TaskRepository.change(localId, TaskEdit)` applies one edit in a transaction, marks the task as changed and refuses read-only lists, gone lists and conflicts.
- **`app`:**
  - `ShoppingListViewModel` holds the open list's items, groups the open ones with `ItemGrouping` (alphabetical, primary-strength `Collator`), and keeps the done ones of the last 24 hours.
  - `add(text)` reads a typed quantity with `ShoppingQuantity.fromInput`, points out an open duplicate, and otherwise creates the item.
  - `AddItemBar` keeps the input text in its own `rememberSaveable` state.
- Room is at schema version 4. This change adds no column.

## Goals / Non-Goals

**Goals:**

- A suggestion appears with the first letter and needs no network.
- Re-adding something the household bought before needs no new task on the server.
- The catalog and every rule about names, groups and ranking live in a pure Kotlin module with JVM tests.
- The catalog content lives in data files per language, not in code (R5).

**Non-Goals:**

- A history screen, purchase counts, store order (proposal, Out of scope).
- Changing items the user does not add, for example filling in missing categories in bulk.

## Decisions

### D1 New pure module `shopping-catalog`

The module `:shopping-catalog` (package `io.github.tycho991.kombu.shoppingcatalog`, plugin `kombu.jvm.library`, explicit API) contains:

```kotlin
public enum class CatalogGroup { PRODUCE, BAKERY, MEAT_FISH, COLD_SHELF, STAPLES, CANS_JARS, SPICES_SAUCES,
    BREAKFAST, SWEETS_SNACKS, DRINKS, FROZEN, PERSONAL_CARE, HOUSEHOLD }   // declaration order = store order

public enum class CatalogLanguage { GERMAN, ENGLISH; companion object { fun of(locale: Locale): CatalogLanguage } }

public class ShoppingCatalog {                       // one language
    public val language: CatalogLanguage
    public val items: List<CatalogItem>              // CatalogItem(name, spellings, group)
    public fun groupName(group: CatalogGroup): String
    public fun groupOf(name: String): CatalogGroup?
    public companion object { public fun load(language: CatalogLanguage): ShoppingCatalog }
}

public object GroupOrder { public fun rank(category: String): Int? }  // index of the group in either language

public object Suggestions { public fun rank(query: String, history: List<PastItem>, open: Set<String>,
    catalog: ShoppingCatalog, limit: Int = 8): List<String> }
```

It does not depend on the app, data or `ingredient-parser`. The view model passes only the name part of the typed text, after `ShoppingQuantity.fromInput`.

Alternatives considered:

- The catalog in `ingredient-parser`. That module is about reading text; a product catalog is a different concern and would make its tests and coverage mix two topics.
- The catalog as Android resources (`res/raw-de`). The lookup and ranking would then need Robolectric to be tested, against the project rule to keep such logic in pure modules.

### D2 Catalog files

There is one UTF-8 text file per language as a JVM resource next to the classes, `io/github/tycho991/kombu/shoppingcatalog/de.txt` and `en.txt`, so that the resource names cannot clash with those of other libraries in the APK. The format is line-based:

```
# comment
[COLD_SHELF] Kühlregal
Milch
Joghurt | Joghurts
Ei | Eier
```

- A header `[KEY] Name` starts a group. The key is the name of a `CatalogGroup`, and the name is the group's name in that language.
- Each following line is one item. Its spellings are separated by `|`. The first spelling is the name Kombu suggests and shows.
- Every file must name all thirteen groups exactly once.

`load` reads the file once. A malformed file, such as an unknown key, a missing group, a spelling twice or an empty item, throws at load time. A JVM test loads both files, so such a file cannot reach a build.

The group names are user-visible text. They live in the per-language files, as R5 allows for starter catalogs, not in code. The code only knows the language-neutral keys.

Each file gets at least 200 items, about 250, spread over all groups. The items are general products without brands, chosen and worded for Kombu (R4, R6). The German file uses the singular for items bought by weight or volume (`Milch`, `Mehl`) and the plural for items bought by count (`Äpfel`, `Eier`). This is how people write shopping lists.

### D3 Matching rules

Names are compared by their key: the words of the name, split at every character that is not a letter or digit, lowercased with `Locale.ROOT` and joined by single spaces (`WC-Reiniger` → `wc reiniger`). The spellings list the variants explicitly (`Apfel | Äpfel`), so the comparison does not need a collator. A map from key to item makes the lookup O(1).

`groupOf(name)` tries, in order:

1. the whole name equals a spelling;
2. an end of the name equals a spelling, from the longest end to the last word (`organic peanut butter` → `peanut butter` before `butter`), so that multi-word items, common in English, win over their last word;
3. from the second-last word to the first, a word equals a spelling (`Milch für den Kaffee` → `milch`);
4. German only: a word ends with a spelling of at least four letters. The longest spelling wins (`Vollmilch` → `milch`).

The end comes first because in German and English the head of a noun phrase is at the end (`frische Milch`, `oat milk`).

`GroupOrder.rank(category)` loads both catalogs once and maps every group name, lowercased, to the `CatalogGroup` ordinal. So `Kühlregal` and `Cold shelf` rank the same.

### D4 Ranking suggestions

`Suggestions.rank(query, history, open, catalog)`:

- The query is the name part, trimmed and lowercased. An empty query gives the recently bought items (spec "Recently bought"): the history alone, latest first.
- A name matches when it, or one of its words, starts with the query. A catalog item matches through any of its spellings and is shown with the first spelling that matches, so `möh` suggests `Möhren` and `schm` suggests `Schmand`.
- The history comes first, sorted by `completedAt` descending; items without `completedAt` come last. Then the catalog items, sorted alphabetically by their first spelling with a `Collator` of the catalog's language.
- A name that equals an open item's name is skipped, and so is a name that equals one already chosen, ignoring case. A catalog item is skipped when one of its spellings equals a history name, so that `Äpfel` from the history and `Äpfel` from the catalog do not both appear.
- The result holds at most `limit` names.

`PastItem(name, completedAt)` is built by the view model from the open list's done items.

### D5 Reopening instead of creating

The new `TaskEdit.Reuse(quantity: String?, category: String?)` runs in one `change` transaction:

1. `todo.reopen()`;
2. `todo.quantity = quantity`;
3. if `todo.categories` is empty and `category != null`, then `todo.categories = listOf(category)`.

This is one local change and one upload. It goes through the existing refusals (read-only, gone, conflict) and the existing ETag check and per-property merge on upload. If another member edited the task in the meantime, the merge or the conflict view decides, as for any change.

`ShoppingListViewModel.add(text)` becomes:

1. Read the quantity and name with `fromInput`. An empty name adds nothing.
2. An open item with the same name (collator equality, as today) → point it out, as today.
3. Otherwise, done items with the same name → `Reuse` on the one with the latest `completedAt`, with the typed quantity and the category from D6.
4. Otherwise → `create` with the category from D6.

`choose(suggestion, text)` calls the same path with the suggestion as the name and the quantity typed in `text`.

### D6 Category of a new item

The category is computed in the view model:

1. An item of the same name with a category in the open list. Done items count too: an open one wins, then the one ticked off last, then the one created last.
2. Else the same in the other chosen lists.
3. Else the catalog: `catalog.groupOf(name)?.let(catalog::groupName)`.
4. Else none.

For this, `TaskRepository.items(listId)` takes `null` for the items of every list, backed by a new `TaskViewDao.visibleInAll()`. It is the same query as `visible` without the list filter. Only a DAO query is added, so the Room schema stays at version 4.

The catalog's group name is written in the app language of the device that adds the item. A household with mixed app languages may therefore get `Kühlregal` and `Cold shelf` as two groups (Risks).

### D7 Group order in `ItemGrouping`

The groups are sorted by the key `(GroupOrder.rank(label) ?: Int.MAX_VALUE, collator key of the label)`, and the group without category stays last. Within a group, the items stay alphabetical.

### D8 Suggestion row in the screen

- `AddItemBar` reports the text and the focus to the view model: `onInput(text, focused)`. The view model keeps them in `screen` and exposes `suggestions: List<String>` in `ShoppingUiState`. The text field itself stays in the composable's state, so typing is not delayed by a flow round trip.
- Above the field, inside the bottom bar and therefore above the keyboard thanks to `imePadding`, a `LazyRow` of `SuggestionChip`s shows the suggestions while the field is focused and the list holds some.
- Tapping a chip calls `choose` and clears the field. A horizontal row costs one chip's height and leaves the list visible, and it is in thumb reach.
- The catalog is loaded once per language in the app container on `Dispatchers.Default`. Until it is loaded, suggestions come from the history only and new items get only learned categories. Loading takes a few milliseconds, so this is practically never visible.

Alternatives considered:

- A dropdown list under the field (`ExposedDropdownMenuBox`). It covers the list and opens downwards, toward the keyboard.
- A vertical list of rows above the field. It is easier to read, but takes up to half the screen above the keyboard.

### Offline behaviour and failures

- Suggestions, reopening and categories work entirely on the local copy, without network. Reopening is uploaded with the next sync like any change.
- If the upload finds the task changed or deleted on the server, the existing conflict handling of task-sync applies. A task deleted on the server while reopened here becomes the conflict "deleted there, changed here", which the user decides.
- The catalog is part of the APK and cannot fail at run time. A broken file fails the JVM tests (D2).

### Test strategy

- **JVM (`shopping-catalog`):**
  - both files load, and every group has items;
  - at least 200 items per language;
  - no spelling appears twice in a language;
  - the scenario lookups (`äpfel`, `frische Milch`, `Vollmilch`, unknown);
  - the compound rule is German only;
  - group order and names in both languages;
  - malformed files throw;
  - ranking: history before catalog, latest first, open names skipped, deduplication, word starts, limit, empty query.

  The thresholds are those of the pure modules, 90 % lines and 80 % branches.
- **JVM (`data`, Robolectric with Room):** `Reuse` reopens, sets and clears the quantity, fills an empty category only, keeps an existing one, and is refused on read-only lists; `allItems` spans the lists.
- **Robolectric (`app`, en and de):**
  - typing shows the suggestions in order;
  - the empty focused field shows the recently bought items;
  - tapping a suggestion with a typed quantity;
  - adding a done item reopens it, without a second task;
  - a new item gets its category from the catalog and from another list;
  - groups in store order.

  The app keeps its 70 % threshold.
- **Manual, against a throwaway Nextcloud in Docker:** a task reopened by Kombu shows as open in Nextcloud Tasks with its category, and a second device sees it open after a sync.
- **On the phone (by the user, on request):** a week of shopping with suggestions.

## Risks / Trade-offs

- [Mixed app languages create two groups for one aisle] → Both rank the same and therefore stand next to each other. A later change can unify them. Households with one language, the common case, are not affected.
- [The compound rule guesses wrong, such as `Hafermilch` → `Kühlregal`, where many stores shelve it with the long-life drinks] → The user corrects the category once. The item keeps it, because it is reopened from then on, and other lists learn it (D6).
- [Reopening loses the dates of earlier purchases] → Only the last one is needed for the ranking. This was the user's decision over a growing list with clean-up.
- [Old duplicates of a name among the done items] → Only the latest is reopened, and the others stay done and unchanged. Suggestions show the name once.
- [Another app's items with the same name but meant differently] → Reopening keeps their name and only changes status and quantity, so nothing is lost. The user can rename or delete them.
- [A long history makes every keystroke rank hundreds of names] → A linear scan of a few hundred to a few thousand short strings takes well under a millisecond; no index is needed.
- [The catalog is written by the developer and may miss items or contain odd choices] → The learning through reopening covers what is missing. The German file is shown to the user for review before archiving (tasks).
