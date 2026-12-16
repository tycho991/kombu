# Tasks

## 1. CalDAV

- [x] 1.1 In `caldav-client`, add `StoreAisle`, `VTodo.storeAisles` and `VTodo.addToAisle(category, place)` for `X-KOMBU-STORE-AISLE` (design D1), with KDoc. Verify with JVM tests:
  - the scenarios of caldav-tasks "Learned order on a store link";
  - a category with spaces, a comma and a semicolon round-trips through `toIcs()` and `parse()`;
  - adding to a category that differs only in case changes its line and adds none;
  - unreadable lines stay unchanged;
  - `./gradlew :caldav-client:check` is green.
- [x] 1.2 In `TaskMerge.merge`, merge the unit `X-KOMBU-STORE-AISLE` additively when both sides changed it (design D2). Verify with JVM tests:
  - the three scenarios of task-sync "Learned store orders merge by adding";
  - a local count below the base is clamped and takes nothing away;
  - an unreadable line only on the device is dropped and one on the server is kept;
  - a link whose `LOCATION` collides still returns a collision;
  - `./gradlew :caldav-client:check` is green.

## 2. Data

- [x] 2.1 Add `TaskEdit.AddToAisle`, `StoreOrder`, and `StoreLinkRepository.learn` and `order` (design D3). Verify with Robolectric tests:
  - learning offline makes the link a pending change with the new line;
  - learning with two links changes only the newest;
  - a read-only list and a gone list are refused and change nothing;
  - `order` adds two links' lines ignoring case and gives the averages;
  - `order` is `null` without learned lines;
  - a synced version of the link from another member reaches the flow.

## 3. App

- [x] 3.1 Give `Visit` a `number` that the detector raises on each new visit and on choosing a different store. Add `StoreOrderLearner` and the `StoreOrderSource` interface implemented by `StoreDetection`, and wire it in `AppContainer` and `ShoppingEntries` (design D4). Let `toggle` report completed ticks of items with a category. Verify with JVM tests, on a fake detector state and fake links, for every scenario of "Learning the order of a store" and "No learning without a linked store", and that reopening reports nothing.
- [x] 3.2 Sort the groups by the learned order in `ItemGrouping`, carry `sortedFor` in `ShoppingUiState`, and show "Sorted for this store" in the store line, in `values/` and `values-de/` (design D5). Verify:
  - with JVM tests of `ItemGrouping` for "Sorting the list in a store": the spec's example, the threshold of two, ties, and categories that differ only in case;
  - with Robolectric tests of the shopping screen for "Sorted for the store", "Leaving the store", "Another list", and the shopping-list scenario "Learned order of the store".

## 4. Checks

- [x] 4.1 Run `./gradlew build` (tests, coverage thresholds, detekt, ktlint, Android Lint, warnings as errors). Verify that it is green, and that CI is green on the pushed commit.
- [ ] 4.2 With the maintainer, check on the phone and note the results in this task:
  - a real visit in a linked store, with the order learned over two visits;
  - the sorted list and its line on the next visit;
  - two phones learning in the same store, and the merged order after sync;
  - the link in Nextcloud Tasks with its `X-KOMBU-STORE-AISLE` lines;
  - TalkBack on the store line.

## 5. Review fixes

- [x] 5.1 Fix the important findings of the review at level high before the dev tag. Verify with tests:
  - store link conflicts are decided without asking (design D2; task-sync "Store link conflicts are decided without asking");
  - `unlink` reports a link in conflict;
  - learning writes only to a link the order is read from;
  - a tick in a store keeps another app's location, and an unreadable store stays on reopening (store-detection design D3);
  - `./gradlew build` is green.
- [x] 5.2 Fix the important findings of the second review round over 5.1. Verify with tests:
  - unlinking removes a link in conflict too, and learning skips it;
  - a new link meeting another version at its address takes the server's version;
  - a read-only answer to the second delete keeps the removal pending and marks the list;
  - `./gradlew build` is green.
- [x] 5.3 Fix the important findings of the third review round over 5.2. Verify with tests:
  - removing a link in conflict aims at the server's version;
  - a link that another app turned into something else is kept as that, whether it was changed or removed here;
  - `./gradlew build` is green.
- [x] 5.4 Fix the important finding of the fourth review round over 5.3. Verify with tests:
  - removing a link in conflict keeps a server version that is no link, as it is;
  - a link changed here whose server version is no link takes that version without what was learned here;
  - `./gradlew build` is green.
- [x] 5.5 From the fifth review round over 5.4 (no important finding): a server version counts as the same link only with the same store, the spec names the exception, and a kept row loses `dueFromTick`. Verify with a sync test for a link pointed at another store, and `./gradlew build` is green.

- [x] 5.6 From the review findings left open at `v0.2.0-dev.26`: renaming or removing a category moves or drops its learned place on the store links of the list, and the merge drops a line the device removed (spec store-order "Renaming a category keeps its learned place", task-sync "Learned store orders merge by adding"). Verify with tests of `renameAisle`, the merge after a rename, and `renameCategory` on links of the list, of another list and in conflict, and `./gradlew build` is green.

## Workflow follow-up

- Review the change at level high before the next dev tag, as AGENTS.md requires.
- Archive `store-order` after `store-detection` and after the maintainer's approval, creating the main spec `store-order` and syncing `shopping-list`, `caldav-tasks` and `task-sync`.
- Update the status doc "Kombu – Projektstatus".
