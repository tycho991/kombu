# Tasks

## 1. Chore logic and starter catalog (`chores`, pure Kotlin)

- [x] 1.1 Create the module `chores` (pure Kotlin/JVM, same convention plugin and quality gates as `shopping-catalog`), with `Module.md`, and add it to `settings.gradle.kts` and the module layers in `build-logic` (README and CONTRIBUTING.md have no module list). Verify that `./gradlew :chores:check` runs green on an empty module.
- [x] 1.2 Add `ChoreInterval` (parse and format `P<n>D`, `P<n>W`, `P<n>M`; `next(from)`; `lastDone(due)`), `Effort` (1/2/3, unreadable → medium), `Urgency` (value, levels fine/soon/due/overdue at 0.75/1/1.5) and `RoomProgress`, with KDoc (design D3, D11). Verify with JVM tests for every scenario of spec household-chores "Interval and due date", "Urgency of a chore" and "Rooms with progress":
  - weekly, and 31 January plus one month;
  - halfway and overdue;
  - two rooms with 75 % and 25 %;
  - order in a room;
  - also: a chore without a due date counts as due, and an unreadable interval is no chore.
- [x] 1.3 Add `Fairness.of(completions, today)` with KDoc (design D11). Verify with JVM tests:
  - the spec's two-person example gives 37.5 % and 62.5 %;
  - a 29-day-old completion is not counted;
  - completions without a person are grouped as other apps;
  - the newest display name per login name is shown.
- [x] 1.4 Write the starter catalog files `en.txt` and `de.txt` (resources of the module), with Kombu's own wording: at least 8 rooms and 5 chores per room, the same shape in both. Add `ChoreCatalog.load(language)`, `ChoreLanguage.of(locale)` and `find(typed, existing)` with KDoc. Verify with JVM tests for spec chore-catalog:
  - German and French app languages;
  - every chore has a room, an interval ≥ 1 day and an effort;
  - both files have the same shape;
  - `wipe ho` finds `Wipe the hob`;
  - an existing name is left out.

  Run `./gradlew :chores:check`; coverage, detekt and ktlint stay green.

## 2. Chore properties in CalDAV (`caldav-client`)

- [x] 2.1 Add `VTodo.due` (read `DATE` and `DATE-TIME` in a given zone, write `DUE;VALUE=DATE`, and drop a `DTSTART` that is not before it), `relations` and `addRelation(uid, SIBLING)`, and `interval`, `effort`, `doneMarker`, `doneBy` (login name + `CN`), with KDoc (spec caldav-tasks "Task due date", "Task relations", "Chore and completion properties"). Verify with JVM tests for every scenario of these requirements and of the modified "Tasks keep what Kombu does not use":
  - unknown properties, the reminder and `X-OTHER-APP` still survive;
  - a written chore and completion parse again with ical4j.
- [x] 2.2 Add the parameter `laterDueWins` to `VTodo.merge` / `TaskMerge.merge` (design D7). Verify with JVM tests:
  - a `DUE` collision with `laterDueWins = true` takes the later date and merges the other units;
  - with `false` it stays a collision;
  - the existing merge tests stay green.

  Run `./gradlew :caldav-client:check`.

## 3. Display name of the account (`nextcloud-auth`, `data`)

- [x] 3.1 Return the display name from `NextcloudAuthClient.verifyAccount` (`ocs.data.displayname`; `null` when missing), store it with the login name in the account preferences (not in the encrypted credentials), and expose it to `data` (design D8). Verify:
  - MockWebServer tests for an answer with and without `displayname`;
  - a Robolectric test that sign-in stores it;
  - the existing login tests stay green.

## 4. Local chores (`data`)

- [x] 4.1 Add migration 6→7 (design D1, D2, D10):
  - `task_lists.purpose` defaults to `SHOPPING`; at most one chore list is enforced in the repository (design D1);
  - the chore columns on `tasks`;
  - the purchase triggers are recreated with the shopping-only condition, also in `HistoryCallback`.

  Fill the new columns in `TaskMapping` whenever a row is written. Verify:
  - a Room migration test from 6 with existing lists, tasks, pending changes and purchases keeps all of them, with the use `SHOPPING`;
  - a test that inserting a completed task in a chore list adds no purchase, while a shopping tick still does.
- [x] 4.2 Filter every shopping query and the per-list status by `purpose = SHOPPING`. Add choosing, creating and changing the chore list with the asking rule (spec household-chores "Choosing the chore list", "Changing the chore list asks first", spec task-sync "Choosing task lists"). Verify with Robolectric tests:
  - the chore list never appears in `items`, `purchases`, the list menu or the shopping status;
  - choosing another chore list replaces the first, so there is never a second one, and a shopping list is refused as the chore list;
  - changing with two pending changes reports 2 and keeps the list until confirmed;
  - existing `TaskListRepository` tests stay green.
- [x] 4.3 Add `ChoreRepository` (design D5, D10):
  - `rooms(list, today)`, each room with its chores and urgency from the `chores` module, and `completions(list)` for the fairness view, which picks its own window;
  - `add`, `change` (name, room, interval, effort, due), `delete`, `renameRoom`;
  - `tick` and `undo` in one transaction with `dueFromTick`;
  - ticking off one-off tasks;
  - `startFromCatalog(rooms, today)` with due dates at half an interval rounded up (design D13).

  Verify with Robolectric tests for the scenarios of spec household-chores:
  - "Chores in the task list", "Ticking off a chore" (done, undo, one-off), "Completion entries" (fields, sibling relation);
  - "Editing and deleting a chore" (longer interval, deleting keeps the history), "Renaming a room", "Starting from the catalog";
  - refusals for conflict, read-only, gone and missing chores ("Refused chore edits are pointed out");
  - task-sync "Offline editing of tasks", scenario "Chore ticked off offline".

  Run `./gradlew :data:check`.

## 5. Chore sync (`sync`)

- [x] 5.1 Pass `laterDueWins = dueFromTick` in the push step and clear the flag after upload. Treat "address taken" on creating a completion entry as done by adopting the server's entry (design D6, D7). Verify against `test-caldav-server`:
  - spec task-sync "Ticked off on two phones" uploads the completion, keeps the later due date, and reports no conflict;
  - "Due date edited on both sides" becomes a conflict;
  - spec household-chores "Two people at once" leaves two completions.
- [x] 5.2 Add `ChoreReconcile` after a successful pull of the chore list (design D6, D9):
  - it turns chores completed in another app into a completion with the deterministic UID, reopens them and sets the later due date;
  - it marks completion entries older than 365 days by the app clock as deletes, at most 200 per sync, only in writable lists;
  - it refreshes the display name when it is missing, through `DisplayNameSource`, which `AccountService` extends.

  Verify against `test-caldav-server`:
  - "Ticked off in Nextcloud Tasks";
  - "Two devices see it" leaves one entry;
  - pruning a 13-month-old entry, and nothing in a read-only list;
  - a failed write stays pending.

  Run `./gradlew :sync:check`.

## 6. Household area (`app`)

- [x] 6.1 Add `Area.HOUSEHOLD` at the end with its icon and label, the area route, and the chore list choice screen (design D12). Add the strings in `values/` and `values-de/`. Verify with Robolectric:
  - spec shopping-list "Areas of the app": four areas, at most 64 dp, back to the household;
  - household-chores "First open", "Choosing a shared list", "A shopping list is not offered" and "Choosing offline";
  - shopping-list "The chore list is not offered" and "Only the chore list";
  - the existing area and navigation tests stay green.
- [x] 6.2 Add the room list and the room screen with urgency bars and level names, tick-off with undo snackbar, the status light and pull to sync. Add the strings in `values/` and `values-de/`. Verify with Robolectric compose tests:
  - "Rooms with progress", "Ticking off a chore" (done, undo, one-off);
  - "A task without a room";
  - "Read-only and gone chore lists";
  - "Sync status of the household area".
- [x] 6.3 Add the bottom field with catalog suggestions and the chore sheet for adding and editing: name, room (existing rooms offered), interval as number plus unit, effort, next due, and delete. Also add room renaming, the catalog room picker for an empty list, and refused-edit notices. Add the strings in `values/` and `values-de/`. Verify with Robolectric compose tests:
  - input-bar "Same input bar in every area" (look, hint);
  - household-chores "Adding a chore" (from a suggestion, due now), "Editing and deleting a chore", "Renaming a room", "Starting from the catalog";
  - "Refused chore edits are pointed out".
- [x] 6.4 Add the fairness view from the area's top bar, and open conflicts in the generalized `TaskConflictScreen` with chore labels (interval, effort, due date). Add the strings in `values/` and `values-de/`. Verify with Robolectric compose tests:
  - "Fairness view" (two people, older completions, other apps);
  - "Conflicts on chores";
  - the shopping conflict tests stay green.

  Run `./gradlew check` for the whole project: Lint, detekt, ktlint, coverage and warnings stay green with no new baseline.

## 7. Integration

- [x] 7.1 Run `./gradlew check` and CI on `dev` green. Run `openspec validate household-chores --strict`.
- [ ] 7.2 Device check on the Pixel with a build of this change, only with the maintainer's OK; restore the screen timeout afterwards:
  - choose or create the chore list and start from the catalog;
  - tick off with undo;
  - the list in Nextcloud Tasks shows chores with due dates and completions as plain completed tasks;
  - ticking off a chore in Nextcloud Tasks reopens it in Kombu after a sync;
  - the shopping list is unchanged and does not show the chore list;
  - the look of the area and the field with the keyboard open.

  Partly done; the maintainer chose to archive without the rest (2026-12-09). Seen in use:
  - the chore list was chosen and started from the catalog on the Pixel on 2026-12-07;
  - on 2026-12-09, on the Pixel, the area showed the rooms with progress and due counts, and a room listed its chores with level, due date and interval;
  - another household member added a chore of their own and ticked it off. Its completion entry on the server is a plain completed sibling task with `X-KOMBU-DONE-BY` and `CN`, as specified;
  - on 2026-12-09 the household's chores from the former app were written to the list over CalDAV in Kombu's format, replacing the unmodified catalog chores.

  Skipped: tick off and undo on the device, ticking off in Nextcloud Tasks, the shopping list check, and the keyboard look.

## Workflow follow-up

- Code review at level high over everything since the previous dev tag; fix or reject every important finding with a reason.
- Publish a dev release by the rules of AGENTS.md.
- Archive the change with `/openspec-archive-change household-chores` and update the status doc.
- Later changes: overdue reminders, points and challenges (O18), vacation pause.
