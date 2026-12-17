# Design

## Context

See proposal.md for the motivation and specs for the behavior. What exists on `dev` after `store-detection`:

- A store link is a completed helper task (`TaskKind.STORE`) in a shopping list. Its store id, name and position are extracted into columns of `tasks`; the whole iCalendar text stays in `local` or `base`, and `shown` is the version the device shows.
- `StoreDetector` keeps the current `Visit` in memory. A new `Visit` object starts whenever a position matches another store or none. `choose()` and `notInStore()` change the store of the current visit.
- `ShoppingListViewModel.toggle` asks `storeOfVisit()` and ticks off with `TaskEdit.CompleteIn(store)`.
- `ItemGrouping.groups(open, order)` sorts the catalog groups by `GroupOrder`, then other categories with a `Collator` of strength `PRIMARY`, then the items without category.
- `TaskMerge` (caldav-client) merges per unit. A unit is all lines of one property name, sorted. A unit changed differently on both sides is a collision, except `DUE` with `laterDueWins`.

## Goals / Non-Goals

**Goals:**

- One place to learn from (the tick in the shopping list) and one to read from (a flow of the learned order of a store in a list).
- No database migration: the order is read from the iCalendar text of the links.
- Concurrent learning never becomes a conflict, and never loses or doubles an observation.

**Non-Goals:**

- A better statistic than the average place, such as pairwise ordering. The data format allows a later change to add properties without breaking this one.
- Learning from history (tasks ticked off before this change, or ticks in other apps).

## Decisions

### D1 The property: one line per category, visits and sum

`X-KOMBU-STORE-AISLE:<visits> <sum> <category>` per category. Visits and sum are whole numbers; the category is the rest of the value and may hold spaces. ical4j escapes commas and semicolons of the text value, so any category name round-trips.

`caldav-client` gets:

- `VTodo.storeAisles: List<StoreAisle>`, which reads the lines that fit and skips the others;
- `VTodo.addToAisle(category, place)`, which raises visits by one and the sum by `place` on the line whose category is equal ignoring case, or adds a new line. Lines Kombu cannot read stay untouched;
- `VTodo.renameAisle(from, to)`, which moves the counts of `from` to `to`, adding them to a line `to` already has, or drops them when `to` is null. `TaskRepository.renameCategory` calls it on every store link of the list that is not in conflict, so renaming or removing a category keeps the order learned for it (found in the review before the dev tag).

Alternatives:

- One property with all categories (a JSON or list value): a single line changes on every tick, so two phones always touch the same text, and other apps see an unreadable blob.
- Storing the order of categories (a sequence) instead of counts: merging two sequences changed on both sides has no simple correct rule, while sums add up.

Visits and a sum instead of the average keep every observation countable, which the additive merge needs (D2).

### D2 Additive merge of `X-KOMBU-STORE-AISLE`

In `TaskMerge.merge`, when the unit `X-KOMBU-STORE-AISLE` changed on both sides and differs, it is removed from the collisions. The merged task takes the server's lines, and adds per category, ignoring case, what the device added since the base: local minus base, clamped at zero for visits and sum each. A category only the device has is added with the device's spelling. A category the base has and the device no longer has was renamed or removed here; it is dropped from the server's lines too, so the old name does not return with the counts another phone added to it meanwhile. Lines Kombu cannot read come from the server only.

This is unconditional, unlike `laterDueWins`: only store links carry the property, and adding is always right for counts. Every other unit, including `LOCATION`, `GEO` and the completion of the link, still collides as before (spec task-sync "Learned store orders merge by adding").

Alternative: let the last writer win. One phone's whole visit would be lost on every concurrent upload.

No screen shows store links, so a link can never be a conflict the user has to decide (found in the review before the dev tag). The sync decides it instead:

- a link changed here and deleted on the server is removed here, on the pull and on the push;
- a link deleted here and changed on the server is deleted on the server in its new version, unless another app made it something other than a link of the same store: then that version is kept;
- a link whose changes collide in other units keeps the server's version, whatever it is, and what this device learned since the last sync is dropped; so does a new link that meets another version at its address;
- a task with the link marker but no readable store is no link, so it is shown and keeps its conflicts like any task;
- removing a store from a list removes its links in conflict too, aiming at the server's version, or keeps that version when another app made it something other than a link of the same store; learning skips links in conflict;
- a link changed here whose server version is no longer a link of the same store takes that version without merging what was learned here.

Removing a link is a person's decision, while learned counts are derived from ticks, so the removal wins. A collision needs another app to edit the link, which is rare, and losing one device's few visits there is cheap.

### D3 Data: learning on the newest link, reading from all

`TaskEdit.AddToAisle(category, place)` applies `addToAisle` like the other edits, so a tick in a store becomes a pending change of the link and works offline (R2).

`StoreLinkRepository` gets:

- `learn(listId, storeId, category, place): EditResult`. It finds the links of the store in the list (`storeLinksOf`), takes the one with the latest completion time, then the highest local id, and changes it through `TaskRepository.change`. A gone or read-only list is refused like `link`; a link in conflict is refused by `change` as for any task.
- `order(listId, storeId): Flow<StoreOrder?>`. It parses the `shown` text of every link of the store in the list and adds visits and sums per category, ignoring case, keeping the spelling of the newest link. It returns `null` when nothing is learned. The flow re-emits on every change of `tasks`, like `linkedStores()`. A store has one or two links per list, so parsing on each emission costs little.

`StoreOrder` holds the average place per category key and answers `placeOf(category)`.

Alternative: extract the order into a new column (migration 10 → 11). This is faster, but it duplicates data that changes on every sync, for a few links per list.

### D4 Learning in the app: the visit and the ticked categories

`Visit` gets a `number`, which the detector raises whenever it starts a new visit (a new match, no match, or detection turned off), and whenever `choose()` picks a different store. `notInStore()` ends learning by clearing the store.

`StoreOrderLearner` (app, `stores/`) keeps the categories ticked in the current visit per list, in memory: a key of visit number, store id and list id, and the list of category keys already ticked. It drops them when the key changes. `ticked(listId, category)`:

1. Returns at once without a store, with detection off, or when the store is not linked to `listId`.
2. Ignores a category already in the list of this key; otherwise appends it.
3. Calls `learn` with the category's position in that list as the place.

A refused `learn` (read-only list, link in conflict) is silent: learning is a side effect, and the tick itself succeeded.

`ShoppingListViewModel` gets a `StoreOrderSource` parameter in place of the `storeOfVisit` lambda. It has:

- `current()`, the store to record;
- `ticked(listId, category)`;
- `order(listId): Flow<SortingStore?>`, the learned order and the store's name while the visit's store is linked to the list.

`StoreDetection` implements it; tests use a fake. `toggle` calls `ticked` after a completed tick of an item with a category, and not after reopening.

Alternative: count places in the view model. The memory would be lost with the screen, so leaving and reopening the list in the same visit would start again at place 0.

### D5 Sorting and the store line

`ItemGrouping.groups(open, order, learned)` takes the `StoreOrder` of D3. When at least two of the groups have a place, those groups come first by average place, ties broken by the usual comparator. Then the remaining groups come in the usual order. Categories are matched through the same collator keys as the grouping, so `kühlregal` and `Kühlregal` meet.

`ShoppingUiState` gets `sortedFor: String?`, the store's name while the groups are sorted by a learned order. The store line takes a `sorted` flag from the shopping screen and shows the new string `store_sorted` ("Sorted for this store" / "Nach Ladenreihenfolge sortiert") below the store's name. The "Done" section and suggestions are not touched.

## Risks / Trade-offs

- [The average place depends on how many categories a visit has: a short trip for frozen food puts `Tiefkühl` at place 0] → Most visits to one store are similar trips. Learning needs two categories before it sorts. The format allows a later, better statistic (Non-Goals).
- [A wrongly detected store learns a wrong order] → Learning only happens in stores linked to the open list, which the user linked deliberately. A wrong store can be corrected in the sheet before ticking.
- [A link in conflict stops learning until the conflict is decided] → It is a rare case, and the conflict screen already shows it. The learning edit is refused, so it cannot make the conflict worse.
- [The link task changes on every first tick of a category, so the sync uploads it more often] → At most one change per category per visit, and uploads are batched by the existing sync.
- [Other apps that rewrite the task may drop X-properties] → They would drop the link marker too. R1 is kept as before; nothing new is at risk.

## Migration Plan

No database migration and no server change. Old versions of Kombu keep `X-KOMBU-STORE-AISLE` lines unchanged, since unknown properties are preserved. They merge two changed orders as a conflict, which the user can decide. Rollback means reverting the app; learned lines stay on the links, harmless.

## Offline behavior and failure modes

- Learning is a local edit of the link and needs no network. It is uploaded with the next sync, and merged with D2 if another phone learned meanwhile.
- Sorting reads only the local copy. Without detection or a position, the list keeps the usual order.
- A failed or refused edit changes nothing and shows nothing.

## Test strategy

- **JVM, caldav-client:**
  - property reading, writing and skipping of unreadable lines (spec caldav-tasks "Learned order on a store link");
  - the merge scenarios of task-sync "Learned store orders merge by adding", plus the clamp when the local count went down, and a collision of `LOCATION` beside it.
- **Robolectric, data:**
  - `learn` offline, on the newest of two links, refused on a read-only list;
  - `order` summing two links ignoring case;
  - a synced change of another member reaching the flow.
- **JVM, app:**
  - `StoreOrderLearner` for every scenario of "Learning the order of a store" and "No learning without a linked store";
  - `ItemGrouping` for "Sorting the list in a store", including ties and the threshold of two.
- **Robolectric, app:** the shopping screen with a fake detector and links, for:
  - the sorted list and the "Sorted for this store" line;
  - returning to the usual order after "Not in a store";
  - another list keeping its order.
- **Device:** a real visit, and two phones learning in one store, checked in task 4.2.
- **Coverage:** new code lives in modules with thresholds (caldav-client, data, app), and each function above has a direct test, so the thresholds hold without being lowered.
