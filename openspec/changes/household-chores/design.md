# Design

## Context

The motivation is in proposal.md under "Why", and the behavior is in the specs of this change. This design covers how the chores fit onto what exists.

- **Task lists and sync.** `caldav-client` has `VTodo`, which reads and writes single properties and keeps everything else, and `TaskMerge`, which merges per property (design D7 of task-sync). `data` keeps each chosen list in `task_lists` and each task in `tasks`, with base, local and server iCalendar text and some extracted columns. `sync` runs `TaskSyncEngine` with a pull and a push step. Every chosen list is a shopping list today: `TaskRepository.items` and the shopping screens read all of them.
- **Purchase history.** SQLite triggers on `tasks` record every tick-off as a purchase (design D4 of thumb-reach-layout). They do not look at the list.
- **Areas.** `Area` (`RECIPES`, `PLAN`, `SHOPPING`) lives in `ShoppingPreferences`; `AreaBar` draws it. The plan area shows the pattern for "one collection at a time, chosen on a screen" (spec meal-plan, "Choosing the plan calendar").
- **Starter catalog.** `shopping-catalog` is a pure Kotlin module that reads one text file per language. The chore catalog follows the same pattern.
- **The account.** `NextcloudAuthClient.verifyAccount` already calls OCS `cloud/user`, but drops the answer, which holds the display name. The account stores only the login name.

## Goals / Non-Goals

**Goals:**
- Chores and completions that read sensibly in Nextcloud Tasks and Tasks.org (R1) and never lose a tick (R2).
- All chore logic is pure Kotlin and tested on the JVM: interval arithmetic, urgency, progress, fairness, catalog, and the mapping between tasks and chores.
- The shopping list behaves exactly as before for existing users. Their lists keep their tasks, pending changes and purchase history.

**Non-Goals:**
- No change to how task sync downloads and uploads. Chore lists are ordinary chosen lists.
- No server-side logic and no collection property for rooms or their order.

## Decisions

### D1 Use of a list: a column on `task_lists`

`task_lists` gets a column `purpose` (`SHOPPING`, `CHORES`). Migration 6→7 sets it to `SHOPPING` for every existing row. Choosing the chore list stores a row with `CHORES`. At most one such row is enforced in the repository, inside the transaction that chooses the list: a partial unique index would be the natural guard, but Room's schema validation rejects indexes it does not declare, and its `@Index` cannot carry a `WHERE`.

What filters by use:
- the shopping queries (`items`, `purchases`, list menu, status per list) read only lists with the purpose `SHOPPING`;
- the chore repository reads only the `CHORES` list;
- the sync engine is unchanged.

*Alternative:* a separate table for the chore list. Rejected: the sync, the conflict handling and the pending counts would have to be duplicated or generalized for no gain.

### D2 The purchase triggers ignore chore lists

Migration 6→7 drops the purchase triggers and creates them again with a condition that the task's list is used for shopping (`(SELECT purpose FROM task_lists WHERE localId = NEW.listId) = 'SHOPPING'` in its `WHEN`). `HistoryCallback` creates the same new version for new installs. A test asserts that ticking off a chore and inserting a completion entry add no purchase.

### D3 How a chore is stored

All in one VTODO of the chore list, no `RRULE`:

| Meaning | Property |
|---|---|
| name | `SUMMARY` |
| room | first value of `CATEGORIES` |
| interval | `X-KOMBU-INTERVAL`: `P<n>D`, `P<n>W` or `P<n>M`, with n ≥ 1 |
| effort | `X-KOMBU-EFFORT`: `1` light, `2` medium, `3` heavy; missing or unreadable means medium |
| next due | `DUE;VALUE=DATE` |
| state | `STATUS:NEEDS-ACTION`: a chore stays open, and ticking it off only moves `DUE` |

Interval arithmetic uses `java.time.LocalDate`: `plusDays`, `plusWeeks`, `plusMonths`, where `plusMonths` clamps to the month's last day. "Last done" is `DUE` minus the interval. The urgency is `days(lastDone, today) / days(lastDone, due)`, so a monthly chore uses the real length of its month.

- A chore without `DUE` (made by hand in another app with the interval property) counts as due today.
- An unreadable interval makes the task a one-off task.

`DUE` is the single source of urgency. The completion entries are history only, so a pruned or missing history never changes urgency.

*Alternatives:*
- `RRULE` with `DUE`: other apps repeat from the old due date, not from completion (against R3).
- Computing urgency from the newest completion: it would depend on every device having downloaded every entry, and would break when entries are pruned.

### D4 How a completion is stored

A completion is its own VTODO in the chore list:

| Property | Value |
|---|---|
| `UID` | a random UUID for a tick in Kombu; for a completion from another app, `<chore UID>-done-<COMPLETED as UTC basic format>` (D6) |
| `SUMMARY` | the chore's name at that time |
| completion | `STATUS:COMPLETED`, `COMPLETED`, `PERCENT-COMPLETE:100` |
| `RELATED-TO;RELTYPE=SIBLING` | the chore's `UID` |
| `X-KOMBU-DONE` | `1`, the marker |
| `X-KOMBU-DONE-BY;CN=<display name>` | the login name; missing for completions from other apps |
| `X-KOMBU-EFFORT` | the chore's effort at that time, so a later change of effort does not rewrite history |

The relation type is sibling because Nextcloud Tasks and Tasks.org nest a parent relation as a subtask. They would then show every completion under its chore, and deleting the chore there would delete its history.

Each completion is created at a new address. Two people ticking at once therefore only add resources, and nothing can collide.

A task is a completion when it carries `X-KOMBU-DONE`; it is a chore when it carries a readable `X-KOMBU-INTERVAL`; anything else is a one-off task (spec "Chores in the task list").

### D5 Ticking off writes two tasks in one transaction

`ChoreRepository.tick(chore)` runs one Room transaction:
- it creates the completion entry (a pending create);
- it changes the chore's `DUE` to today plus the interval (a pending change) and sets the extracted flag `dueFromTick` on the chore's row.

Undo runs the reverse in one transaction: it deletes the not-yet-uploaded completion, which leaves nothing to upload, and restores the chore's previous local iCalendar text, kept in memory by the view model for the undo time. If the completion was uploaded already (a sync ran within the undo time), undo deletes it like any task and restores the old `DUE` as a normal change. Undo waits until no sync runs, so that it never meets the upload of its own tick halfway, and asks for a sync when it leaves changes to upload. Leaving the area ends the undo offer, and the tick goes to the sync.

Ticking off a one-off task completes it like a shopping item and also writes a completion entry, so that the fairness view counts it.

### D6 Chores completed in other apps

After the pull of the chore list, a step `ChoreReconcile` in `sync` looks for chores with `STATUS:COMPLETED` and no pending change. For each one, in one transaction, it:
- creates a completion entry with the deterministic `UID` of D4 and no person;
- reopens the chore;
- sets `DUE` to the later of its current `DUE` and the completion day plus the interval.

The push step of the same sync uploads both.

When two devices do this for the same completion:
- the second create finds the address taken; for a completion entry the push step treats this as already done and adopts the server's entry in place of the local create;
- the reopen on both devices is the same change, which the per-property merge accepts.

A chore completed elsewhere that has a pending local change goes through the normal merge first. Then the next sync's reconcile handles it.

### D7 Merging due dates: the later wins after a tick

`TaskMerge.merge` gets a parameter `laterDueWins`. When it is true and `DUE` collides, the merge takes the later date instead of reporting a collision. The push step passes `laterDueWins = dueFromTick` of the local row. `dueFromTick` is set by `tick` and by `ChoreReconcile` when it records a completion from another app (D6), and cleared by any other edit of `DUE` and by a successful upload. Nothing is lost: the losing side's tick is still recorded in its own completion entry (spec task-sync "Due dates of chores merge to the later date").

### D8 The person: login name and display name

- **Getting the display name.** `verifyAccount` returns the display name from the OCS answer (`ocs.data.displayname`). Kombu stores it next to the login name in the account preferences; it is not a secret, so it is not stored with the encrypted credentials. Accounts signed in before this change fetch it with the same call on their next sync. Without it, completions carry the login name as `CN`.
- **Where the person comes from.** The fairness view groups by login name and shows the newest `CN` seen for it.
- **Privacy.** Persons are only ever read from the household's own list and never leave it.

### D9 Pruning old completions

After a successful chore sync, `ChoreReconcile` marks completion entries with `COMPLETED` older than 365 days by the app's clock (not by server time) as pending deletes, at most 200 per sync, and only when the list may be written. The next push deletes them. A "gone" answer counts as done, as for every task delete.

The app's clock is used for the same reason as in the purchase history: a wrong date from another client must not erase the history.

### D10 Local columns for chores

Migration 6→7 adds nullable columns to `tasks`, extracted from the shown version like `summary` and `quantity`:
- `kind` (`CHORE`, `DONE`, `ONE_OFF`)
- `dueDay` (epoch day)
- `interval` (raw text)
- `effort`
- `relatedUid`
- `doneBy`, `doneByName`
- `dueFromTick`

Existing rows get `NULL`, which is right for shopping lists. The columns are filled whenever a row is written, also for shopping lists, where they stay unused. The chore queries then filter and sort in SQL; urgency is computed in Kotlin from `dueDay` and `interval`.

### D11 The new module `chores`

A pure Kotlin/JVM module with no Android dependency:
- `ChoreInterval`: parse and format, `next(from)`;
- `Urgency`: value, level buckets 0.75 / 1 / 1.5;
- `RoomProgress`;
- `Fairness`: 28 days, weights 1/2/3, "other apps" group;
- `ChoreCatalog`: one text file per language with room headers and lines `name | interval | effort`, chosen by `CatalogLanguage`-like logic, plus `find(typed, existing)`.

`app` and `data` depend on it. The catalog files are Kombu's own wording. A test checks the structure rules of spec chore-catalog, including that both languages have the same shape.

### D12 The household area in the app

- `Area.HOUSEHOLD` is added at the end of the bar, so `lastArea` values stored before stay valid. Its icon is a Material symbol (cleaning), like the other icons.
- **Screens:**
  - the room list, with a status light and pull to sync;
  - a room's chores, each with tick, urgency bar and level;
  - the chore sheet, also used for adding;
  - the catalog room picker;
  - the fairness view, opened from the area's top bar;
  - the chore list choice, built like the plan calendar choice.
- The bottom field reuses `BottomInputBar` with catalog suggestions from `ChoreCatalog.find`. "Add" opens the chore sheet prefilled.
- Undo and refused-edit notices use the area's snackbar host, as in the shopping list.
- A conflict opens the existing `TaskConflictScreen`, generalized to label chore properties.
- The status light counts a tick once: a tick changes its chore and adds a completion entry, and the pending count of a task list leaves completion entries out. A completion is uploaded with the chore it belongs to.

### D13 Starting due dates from the catalog

Catalog chores start due half an interval from today, rounded up to a whole day. A whole household of chores therefore does not start overdue, and does not become due on the same day. Chores added by hand default to one interval from today. The user can change both in the chore sheet.

### Offline behavior and failures

Everything except choosing or creating the chore list works offline:
- ticking off, undo, adding, editing, deleting, renaming rooms and the fairness view use the local copy;
- pending changes upload with the next sync, with the existing retry and backoff.

Failures behave as in task sync:
- rejected credentials stop the sync and keep all data;
- a read-only list refuses writes, which are marked as refused;
- a gone list keeps its pending tasks.

`ChoreReconcile` runs only after a successful pull of the chore list. If its writes fail, they stay pending.

## Risks / Trade-offs

- **[Completed entries clutter other apps' "completed" views]** → They are named like their chore and are hidden by default in Nextcloud Tasks. Pruning after a year bounds them. Rough size: about 30 chores with an average 10-day interval make about 1,100 entries a year.
- **[First sync of a long-used chore list downloads all entries]** → One `calendar-multiget` per batch, as for shopping lists. A year of entries is a few hundred KB.
- **[Another app edits `DUE` of a chore by hand]** → That is a legitimate way to postpone; Kombu takes it as the new due date.
- **[A chore completed elsewhere while its interval was changed here]** → The merge handles the properties. Reconcile uses the merged interval.
- **[Display name changes]** → Old completions keep the old `CN`. The view shows the newest one per login name.
- **[Migration recreates triggers]** → A migration test covers 6→7 with existing shopping data and purchases.
- **[`laterDueWins` hides a manual change made on another device at the same time as a tick here]** → The tick is the more recent fact about the chore. The spec keeps a conflict when both sides edited by hand.

## Migration Plan

- Room migration 6→7:
  - adds `task_lists.purpose` with default `SHOPPING`;
  - adds the chore columns to `tasks`;
  - recreates the purchase triggers with the list condition.
- Existing users see the new area with "choose or create a chore list" and nothing else changes.
- **Rollback:** a downgrade is not supported, as for earlier migrations. A dev release can be replaced by the next one.

## Test strategy

- **JVM, pure modules:**
  - `chores`: intervals, month ends, urgency levels, progress, fairness with the spec's numbers, catalog structure and search;
  - `caldav-client`: `DUE` read and write including date-time and `DTSTART`, `RELATED-TO` with `RELTYPE`, the `X-KOMBU-*` properties with `CN`, and `laterDueWins` in `TaskMerge`;
  - fixtures use invented rooms, chores and persons (R4).
- **JVM with Robolectric (`data`, `sync`):**
  - migration 6→7;
  - the use filter;
  - purchase triggers that ignore chores;
  - tick and undo in one transaction;
  - reconcile with two devices against `test-caldav-server`, including the taken address;
  - pruning;
  - the merge on two phones.
- **Robolectric compose tests (`app`):**
  - the area in the bar and `lastArea`;
  - first open and list choice;
  - catalog start;
  - rooms and order;
  - tick with undo;
  - chore sheet;
  - fairness view;
  - read-only list;
  - refused edits;
  - the input field look and hint.
- **Coverage.** The per-module thresholds apply to the new module from the start, and the new code in `caldav-client`, `data`, `sync` and `app` is covered by the tests above.
- **Device.** The Pixel check (only with the maintainer's OK) covers:
  - real Nextcloud Tasks and Tasks.org showing chores and entries;
  - ticking off there;
  - two phones ticking at once;
  - the look of the area.

## Open Questions

- The exact rooms and chores of the starter catalog (wording and intervals) are drafted in the catalog task and can be tuned after use without changing the specs.
