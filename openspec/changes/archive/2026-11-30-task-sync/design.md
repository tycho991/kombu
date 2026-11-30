# Design

## Context

See proposal.md for why. The state this design builds on:

- **`caldav-client`** (pure) has `CalDavClient`:
  - `taskLists`, `createTaskList`, `taskEntries`, `fetchTasks` (multiget in batches of 50);
  - `putTask` with `Expected.New` or `Expected.Version(etag)`, and `deleteTask`.

  Writes return `WriteResult.Written(etag?)`, `Conflict`, `Gone` or `ReadOnly`. `VTodo` reads and writes one task with ical4j and keeps everything it does not touch.
- **`data`** holds Kombu's Room database `KombuDatabase` (file `recipes.db`, version 2). It has the tables `recipes` and `sync_status`, the migration 1 → 2, and an exported schema. `RecipeRepository` implements `AccountLocalData` (`unsyncedCount`, `clearAll`, `credentialsAccepted`). `SyncProblem` lives in `data`.
- **`sync`** holds the recipe `SyncEngine` with its pull and push steps. It writes through a compare-and-set store interface (`LocalRecipeStore.replace(expected, updated)`), and a process-wide `Mutex` inside the engine serialises runs. `SyncWorker` and `SyncScheduler` (WorkManager) trigger runs; `withoutSync` lets logout delete data while no run writes.
- **`app`**: `AppContainer` builds the `OkHttpClient`, the repositories, the engine and the scheduler. Logout wraps `AccountLocalData` to cancel work and clear the data under `withoutSync`.
- `backup_rules.xml` and `data_extraction_rules.xml` exclude `recipes.db` and its journal files, so any table in that database is excluded.
- Nextcloud 31 answers writes into a read-only share with `404`. `caldav-client` maps that to `ReadOnly` (found by its manual check).

## Goals / Non-Goals

**Goals:**

- One sync run covers recipes and tasks, with one lock, the same triggers and separate problems.
- No local change is lost or overwritten: every write is guarded by an ETag, and merges keep both sides' changes.
- The merge lives next to the iCalendar code in `caldav-client`, so it is pure and tested to the pure-module thresholds.

**Non-Goals:**

- Incremental `sync-collection` REPORTs.
- Uploading tasks in parallel.
- Ordering tasks or aisle groups; the shopping-list and catalog changes decide those.

## Decisions

### D1 Module split

| Module | Gets |
|---|---|
| `caldav-client` (pure) | `VTodo.merge(base, local, server)` and `VTodo.sameContent(other)` |
| `data` | Room entities and DAOs for task lists, tasks and the task sync status; migration 2 → 3; `LocalTaskStore` (interface) and `RoomTaskStore`; `TaskListRepository` for choosing lists and the status; `TaskRepository` for local edits, conflicts and logout cleanup |
| `sync` | `TaskSyncEngine` with `TaskPullStep` and `TaskPushStep`; `SyncRunner`, which owns the lock and runs both engines |
| `app` | `CalDavClient` and `TaskRepository` in `AppContainer`; the logout wrapper covers both repositories |

`data` and `sync` depend on `caldav-client`. As with recipes, `TaskSyncEngine` talks to the `LocalTaskStore` interface, so its tests run on the plain JVM with an in-memory store.

Alternative considered: the merge in `sync`. It needs ical4j's property model, which `VTodo` deliberately hides. Keeping it in `caldav-client` avoids exposing ical4j types across modules.

### D2 Local data model (Room, version 3)

Table `task_lists`, one row per chosen list:

- `localId` (primary key);
- `href` (unique);
- `name`, `color`, `writable`;
- `ctag`: `null` until the first complete pull;
- `state`: `ACTIVE` or `GONE`.

Table `tasks`:

- `localId` (primary key);
- `listId`, a foreign key to `task_lists` with `ON DELETE CASCADE`;
- `href` (unique), which is known from the start, because Kombu names a new task `<uid>.ics` in its list (`TaskList.taskHref`);
- `uid`;
- `baseIcs`, `baseEtag`: the last synced version (`null` for a task created locally);
- `localIcs`: the pending local version (`null` when synced);
- `state`: `SYNCED`, `CREATED`, `CHANGED`, `DELETED` or `CONFLICT`;
- `conflict`: `BOTH_CHANGED`, `DELETED_ON_SERVER` or `CHANGED_ON_SERVER_DELETED_HERE`;
- `serverIcs`, `serverEtag`: the server version in a conflict (`null` if it was deleted there);
- `uploadError`: `READ_ONLY`, or `null`;
- the extracted columns `summary`, `categories` (newline-joined), `completed` and `completedAt`, for the shopping list's queries;
- `localChangeAt`.

Table `task_sync_status` has a single row: `lastSuccessAt`, `problem`, `problemDetail` and `localChangeSeq`.

The shown version of a task is `localIcs ?: baseIcs`. Rows in state `DELETED` are hidden from lists.

`MIGRATION_2_3` creates the three tables and touches no recipe data. The schema `3.json` is exported and checked in. There is still no destructive fallback (R2).

Alternative considered: one table per list, or the tasks inside `recipes.db` as JSON blobs. Both were rejected: per-list tables break Room's static schema, and blobs prevent the queries the shopping list needs.

### D3 Choosing lists

`TaskListRepository` offers four calls, beside the flows of the chosen lists and the status (D10):

- `availableLists(): NextcloudResult<List<AvailableList>>`: online, through `CalDavClient.taskLists`, each list marked whether it is chosen.
- `choose(list)`: inserts an `ACTIVE` row with `ctag = null`, so the next run pulls it, and triggers a sync.
- `createList(name)`: online. It calls `createTaskList`, then `choose`. Offline it returns the failure and creates nothing.
- `stopUsing(listId, confirmed)`: if the list has rows in `CREATED`, `CHANGED`, `DELETED` or `CONFLICT` and `confirmed` is false, it returns `NeedsConfirmation(count)`. Otherwise it deletes the list row, and the cascade removes its tasks.

The choice is the set of rows in `task_lists`, stored on the device only.

### D4 Local edits

- **Create:** `create(listId, summary, categories)` creates a task with `VTodo.new(uuid, summary)` and stores it as `CREATED` with `href = list.taskHref(uuid)`.
- **Change:** `change(localId, edit)` with a `TaskEdit` (`Rename`, `SetCategories`, `Complete` or `Reopen`) parses the shown version, apply the change through `VTodo`, and store the result as `localIcs`. A `SYNCED` task becomes `CHANGED`; a `CREATED` task stays `CREATED`.
- **Delete:** `delete` removes a `CREATED` row (nothing to upload) and marks `SYNCED` or `CHANGED` as `DELETED`.

Every edit:

- runs in one transaction;
- sets `localChangeAt`;
- raises `localChangeSeq`;
- clears `uploadError`.

The app then calls `SyncControl.afterLocalChange()`.

Edits are refused with `EditResult.ReadOnly` when the list is not writable, with `EditResult.ListGone` when its state is `GONE`, and with `EditResult.InConflict` while the task is in conflict.

### D5 Sync run

`SyncRunner.run()` takes the lock, runs the recipe engine, then `TaskSyncEngine`, and returns both results (D9). A task run has three steps.

1. **Check.** Nobody signed in ends the run. If the account-wide `credentialsRejected` is set, the run ends with that problem and sends no request. With no chosen list, the run records success without any request.
2. **Pull.** The run calls `taskLists` once.
   - **A chosen list is missing:** mark it `GONE`. Delete its `SYNCED` and `DELETED` rows, and keep the rest (spec "Lists gone from the account").
   - **A list is present:** update `name`, `color` and `writable`, and set `ACTIVE` again if it was `GONE`. If its `ctag` equals the stored one, the list is skipped. Otherwise the run calls `taskEntries` and compares the entries with the rows:

     | Server | Local row | Action |
     |---|---|---|
     | entry, no row | — | fetch, insert `SYNCED` |
     | entry, ETag ≠ `baseEtag` | `SYNCED` | fetch, replace the base |
     | entry, ETag ≠ `serverEtag` | `CONFLICT` | fetch, refresh `serverIcs`/`serverEtag` |
     | entry | `CREATED`, `CHANGED`, `DELETED` | left to push |
     | no entry | `SYNCED` or `DELETED` | delete the row |
     | no entry | `CHANGED` | conflict `DELETED_ON_SERVER` |
     | no entry | `CONFLICT` | `serverIcs`, `serverEtag` := `null` |
     | no entry | `CREATED` | nothing, push creates it |

     Fetches go through `fetchTasks` in batches. A fetched object that `VTodo.parse` cannot read is stored as it is, hidden from lists, and never written. Calendar data arrives through XML, which turns its CRLF line endings into LF; ical4j reads both, and Kombu never sends server text back without parsing it. The new `ctag` is stored only after all fetches of the list succeeded, so an interrupted pull is redone.
3. **Push.** Every row in `CREATED`, `CHANGED` or `DELETED` of an `ACTIVE`, writable list is handled in `localChangeAt` order (D6).

After the push, if `localChangeSeq` grew while the run lasted, push runs once more.

Every outcome is a compare-and-set write: `replace(expected, updated)` or `remove(expected)` succeeds only if the row still equals what the engine read. Otherwise the engine skips the task, and the re-run or the next run handles it. Inserts check, in the same transaction, that the list row still exists, so a list the user stopped using mid-run gets no tasks back.

### D6 Push outcomes

| Row | Request | Outcome |
|---|---|---|
| `CREATED` | `putTask(href, localIcs, New)` | `Written(etag)` → `SYNCED` with base = `localIcs`; `Conflict` → fetch: same content → adopt the server version as base (a lost answer); different → conflict `BOTH_CHANGED` |
| `CHANGED` | `putTask(href, localIcs, Version(baseEtag))` | `Written` → `SYNCED`; `Conflict` → fetch and merge (D7); `Gone` → conflict `DELETED_ON_SERVER` |
| `DELETED` | `deleteTask(href, baseEtag)` | `Written` or `Gone` → delete the row; `Conflict` → fetch: if its content equals the base, the deletion is retried with the new ETag, otherwise conflict `CHANGED_ON_SERVER_DELETED_HERE` |
| any | — | `ReadOnly` → keep it pending, `uploadError = READ_ONLY`, `writable = false` for the list |
| any, in a list the pull found read-only | none | keep it pending, `uploadError = READ_ONLY` |

`Written(null)` (no ETag in the answer) is followed by a fetch of that one task, which stores the server's content and ETag as the base. A server that normalises the text is therefore never mistaken for a change later.

A merged result (D7) is written with `Version(serverEtag)`. A second `Conflict` leaves the task `CHANGED`, with the server version it merged with as its new base and the merged text as its local version, so the next run merges again without undoing the server's changes. Only a collision produces a conflict.

The window from recipe-sync remains: a write succeeds on the server, but the app dies before the transaction. The next run gets `Conflict`. The fetch shows that the server content equals the local version (`VTodo.sameContent`), and the engine adopts it as `SYNCED`. The same check removes false conflicts when the same edit was made on both sides.

### D7 Merging per property

`VTodo.merge(base, local, server): MergeResult` returns `Merged(VTodo)` or `Collision(names)`. It works on the master VTODO:

- **Units of comparison:**
  - a property name with all its occurrences, as their written text in order, so `CATEGORIES` or `ATTENDEE` lines count as one value;
  - completion as one unit: `STATUS`, `COMPLETED` and `PERCENT-COMPLETE` together, so a merge never mixes a completed status with another side's percentage. Two completed versions count as equal whatever their completion times, because two people ticking off the same item made the same change; the merged task keeps the server's completion time;
  - the rest of the object as one unit: the master's sub-components, such as `VALARM`, the other VTODOs, `VTIMEZONE` and the calendar-level properties.
- **Ignored:** `DTSTAMP`, `LAST-MODIFIED` and `SEQUENCE`, which change on every write.
- **Rule per unit:**
  - equal on both sides → that value;
  - changed on one side only → that side's value;
  - changed differently on both sides → collision.
- **Result:** the server version with the local side's changed units applied. It is then marked as changed: `LAST-MODIFIED` and `DTSTAMP` are set to now, and `SEQUENCE` becomes the larger of both sides plus one, when present.

Kombu itself changes only summary, categories and completion. A collision therefore needs another client to change one of these, and the fields of other apps can never collide with a Kombu edit.

`VTodo.sameContent(other)` compares the same units, the ignored properties left out.

Alternative considered: a line-based text merge of the iCalendar files. Folding, property order and parameter quoting differ between writers (seen in `caldav-client`'s round trips), so a text merge would report changes that are none.

### D8 Conflict resolution

`TaskRepository.resolve(localId, Choice)` writes in one transaction:

| Conflict | Keep mine | Take the server's |
|---|---|---|
| `BOTH_CHANGED` | base := `serverIcs`/`serverEtag`, state `CHANGED` | base := server, `localIcs` := null, `SYNCED` |
| `DELETED_ON_SERVER` | base, `baseEtag` := null, state `CREATED` at the same address | delete the row |
| `CHANGED_ON_SERVER_DELETED_HERE` | base := server, state `DELETED` | base := server, `localIcs` := null, `SYNCED` |

"Keep mine" bases the pending change on the server version the user saw. If the server moves again before the push, D6/D7 run the merge again.

### D9 Runner, triggers and problems

Both engines implement a small `SyncJob` interface. The lock moves from `SyncEngine` into `SyncRunner`, together with `withoutSync`, so logout, the recipe run and the task run share it. The `SyncEngineProvider` interface now gives the worker the runner. `SyncScheduler` is unchanged: its triggers start the runner, which covers both.

| Recipe result | Task result | Worker result |
|---|---|---|
| success or not signed in | success or not signed in | `success()` |
| any retryable failure (offline, `5xx`) | any | `retry()` |
| any | retryable failure | `retry()` |
| otherwise | otherwise | `failure()` |

A retry repeats both engines. That is cheap for tasks, because unchanged lists are skipped by their `ctag`.

A Cookbook problem stops only the recipe engine, and the task engine runs anyway (spec "Task sync triggers").

`401` from either engine sets the existing account-wide `credentialsRejected` in `sync_status`. Both engines check it first, so the re-login path of `recipe-sync` covers tasks without change. The task engine reads it through a small `CredentialsState` interface that `RecipeRepository` implements.

Task problems are recorded in `task_sync_status` with the existing `SyncProblem` type. Only `Offline`, `ServerError` and `CredentialsRejected` occur.

### D10 Status

`TaskListRepository.status(): Flow<TaskSyncStatus>` combines:

- `lastSuccessAt` and `problem`;
- per list, the counts of open tasks, pending changes and conflicts, and the list's `writable` and `state`.

The running state comes from `SyncControl.running`, combined in the app, as for recipes.

### D11 Logout

The logout wrapper in `AppContainer` becomes a combined `AccountLocalData`:

- `unsyncedCount()` is the recipe count plus the task count of rows in `CREATED`, `CHANGED`, `DELETED` and `CONFLICT`;
- `clearAll()` cancels the work, then clears recipes and tasks under `SyncRunner.withoutSync`;
- `credentialsAccepted()` stays with `RecipeRepository`, because the flag is account-wide.

`TaskRepository.clearAll()` deletes all list rows, which removes their tasks, and resets `task_sync_status`.

### D12 Dependencies

- **Runtime:** nothing new. `data` and `sync` gain `implementation(project(":caldav-client"))`, and the APK now contains dav4jvm, Ktor and ical4j, with xpp3 already excluded from `app`.
- **ical4j 4.4.0 instead of 4.1.1** (found by the emulator test, task 5.1, and chosen by the user): ical4j 4.1.1 registers its own `java.time.zone.ZoneRulesProvider` at the end of every parse, and Android's runtime has no constructor for it, so every task read failed on the device with `NoSuchMethodError`. 4.4.0 (released 2026-10-02) no longer does this. Its runtime dependencies keep their licenses, and Groovy, Caffeine and jparsec are no longer pulled in at runtime.
- **Test-only, for the instrumented smoke test in `sync`:** `androidx.test:runner` and `androidx.test.ext:junit`, at versions at least two weeks old. Both are Apache-2.0 and free of Play Services. `test-caldav-server` and Room's in-memory database are reused there.

## Offline behaviour and failure modes

- **Offline:** every edit works and is stored at once. The run stops at the first request with `Offline`, records it in `task_sync_status`, and WorkManager retries with backoff. No task is half-applied, because each outcome is one transaction after its requests.
- **Network lost mid-run:** tasks already processed are updated. A list whose pull was interrupted keeps its old `ctag` and is pulled again. A write whose answer was lost is recognised by the content check (D6).
- **Server errors:** a `5xx` stops the run like `Offline`, but as `ServerError(code)`. A `403` or a Nextcloud `404` on a read-only share is `ReadOnly` for that task only, and the run continues.
- **Rejected credentials:** the run stops, `credentialsRejected` is set, no further request is made, and all local data stays.
- **Lists gone:** pending work stays until the user stops using the list (D3).
- **Unreadable server objects** are kept as they are and never written back (D5).

## Test strategy

- **`caldav-client` (JVM, 90 % lines / 80 % branches):** `VTodo.merge` and `sameContent`, with fixture tasks:
  - changes on one side, identical changes on both sides, colliding summaries and categories;
  - completion against a percentage change;
  - a reminder added on the server while Kombu completed the task;
  - recurrence overrides untouched;
  - `SEQUENCE` handling.
- **`sync` (JVM, 80 % / 70 %):** `TaskSyncEngine` against `FakeCalDavServer` and an in-memory `LocalTaskStore`, one test per spec scenario and per row of D5 and D6. This includes:
  - the lost-answer adoption, `Written(null)`, `ReadOnly`, lists gone and back;
  - the `ctag` skip, and the re-run after a change during the run;
  - interrupted pulls.

  `SyncRunner` tests cover the lock, `withoutSync`, the result table of D9, and a Cookbook problem that does not stop the task sync.
- **`data` (Robolectric, 80 % / 70 %):**
  - `RoomTaskStore`, including the compare-and-set writes and the list-exists check on insert;
  - `TaskRepository` edits, choosing, creating, stopping to use a list with confirmation, conflict resolution and the status flow;
  - the migration 2 → 3 with `MigrationTestHelper`, checking that recipe rows survive.
- **`app`:** the combined logout count and cleanup, in the existing logout tests.
- **Emulator (manual, not in CI):** an instrumented test in `sync` runs `TaskSyncEngine` with an in-memory Room database against `FakeCalDavServer` on the device. It creates, completes, merges and deletes tasks. This is the first run of ical4j, dav4jvm with Android's own XML pull parser, and Ktor on ART.
- **Real server (manual):** a temporary JVM check against a throwaway Nextcloud 31 in Docker with two accounts and a shared list. It covers the merge scenarios of the spec with the second account writing through CalDAV, the read-only share, and a list unshared while changes are pending. The container is removed afterwards.

## Risks / Trade-offs

- [ical4j or dav4jvm needs a class Android lacks] → The emulator test runs them on ART before any screen relies on them. A failure there is a blocker to report, with options, before going on.
- [A merge takes a value the user did not expect] → Only properties Kombu edits can collide. Every other unit takes the one changed side's value, and the unit of completion prevents mixed states.
- [Many completed tasks over years slow the pull] → The `ctag` skip avoids listing unchanged lists. Limits on the kept history belong to the suggestions change (proposal).
- [A run that writes after the user stopped using a list] → Inserts check the list in the same transaction, and the cascade removes the rest.
- [The lock now covers both syncs] → A slow recipe image download delays the task sync of the same run. The recipe image step stays as it is; if it becomes a problem, the order can change without touching the specs.

## Migration Plan

- `MIGRATION_2_3` adds the tables. Installs with version 2 keep all recipes and pending recipe changes, and the migration test covers this.
- Rollback to an older APK is not supported by Room downgrades. As before, no destructive fallback is configured, so a downgrade fails instead of deleting data.
