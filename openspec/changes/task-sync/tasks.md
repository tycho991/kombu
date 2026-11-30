# Tasks

## 1. Merge (`caldav-client`)

- [x] 1.1 Implement `VTodo.merge(base, local, server)` and `VTodo.sameContent(other)` (design D7). Verify with JUnit 5:
  - changes on one side, identical changes on both sides, colliding summaries and colliding categories;
  - completion against a percentage change;
  - a reminder added on the server while Kombu completed the task;
  - recurrence overrides untouched;
  - ignored `DTSTAMP`/`LAST-MODIFIED`, and `SEQUENCE` raised past both sides.

  Write KDoc for the new public API, and keep the pure-module thresholds.

## 2. Local data (`data`)

- [x] 2.1 Add the entities, DAOs and `MIGRATION_2_3` for `task_lists`, `tasks` and `task_sync_status` (design D2), export `3.json`, and add `caldav-client` as a dependency. Verify the migration with `MigrationTestHelper`, with recipe rows and pending recipe changes surviving.
- [x] 2.2 Implement `LocalTaskStore` and `RoomTaskStore`, with compare-and-set `replace`/`remove` and inserts that check the list in the same transaction (design D5). Add `CredentialsState`, implemented by `RecipeRepository` (design D9). Verify with Robolectric tests.
- [x] 2.3 Implement `TaskRepository` (design D3, D4, D8, D10):
  - choosing lists, creating a list (online only), and stopping to use a list with confirmation;
  - local edits, refused in read-only and gone lists and during a conflict;
  - conflict resolution, the status flow and `clearAll`.

  Verify the spec scenarios "Choosing a shared list", "Creating a list", "Creating a list offline", "List with pending changes", "Ticking off in the supermarket", "Created and deleted offline", "Keep mine" and "Deleted here, changed there". Also verify every row of the resolution table.

## 3. Task sync (`sync`)

- [x] 3.1 Implement `TaskSyncEngine` with its pull (design D5) against `CalDavClient`. Verify against `FakeCalDavServer` with an in-memory store:
  - every row of the pull table, and the `ctag` skip;
  - lists gone and back, and an interrupted pull that keeps the old `ctag`;
  - unreadable objects kept as they are.

  Cover the spec scenarios "Another household member adds an item", "Unchanged list", "Deleted elsewhere, unchanged here", "Deleted elsewhere, changed here", "List unshared with pending changes" and "Reading offline".
- [x] 3.2 Implement the push (design D6, D7):
  - creates, changes and deletes guarded by ETags;
  - the merge, with one guarded retry;
  - `Written(null)` followed by a fetch, the lost-answer adoption, `ReadOnly`, and `Gone`.

  Implement the re-run after a local change during the run. Verify the spec scenarios "Upload after going online", "Ticked off here, renamed there", "Ticked off on both sides", "Renamed differently on both sides", "Server changes again during a conflict", "Sharing changed to read-only", "Reminder survives ticking off" and "Network lost during a sync".
- [x] 3.3 Implement `SyncRunner` (design D9): move the lock and `withoutSync` out of `SyncEngine`, run both engines, and map their results. Give `SyncEngineProvider` the runner. Verify:
  - the lock and `withoutSync`;
  - the result table;
  - "Cookbook missing", "Rejected credentials" and "Status after an offline sync attempt".

## 4. App wiring (`app`)

- [x] 4.1 Create `CalDavClient`, `TaskRepository`, `TaskSyncEngine` and `SyncRunner` in `AppContainer`. Combine the logout wrapper for recipes and tasks (design D11). Verify with the existing logout tests, extended by "Pending changes of recipes and tasks" and the online and offline logout scenarios clearing task data. Check that the backup rules still exclude the database that holds the task tables ("Backup"). Update `CONTRIBUTING.md` and the modules' `Module.md` files.

## 5. Verification

- [x] 5.1 Add the instrumented smoke test in `sync`: `androidx.test:runner` and `androidx.test.ext:junit` at versions at least two weeks old (design D12). It runs `TaskSyncEngine` with an in-memory Room database against `FakeCalDavServer` on the device. Run it on the emulator, record the result, and stop the emulator afterwards.
  - Result: on an emulator with Android 16 (API 36), the first run failed. ical4j 4.1.1 throws `NoSuchMethodError` for `java.time.zone.ZoneRulesProvider.<init>` on every parse, because Android's runtime has no such constructor. With ical4j 4.4.0 (user decision, design D12) the test passes: it chooses a list, syncs, merges a completion with a rename from the server, keeps a time zone, a reminder and an unknown property, creates and deletes a task. All JVM tests pass with 4.4.0 too.
  - API 29 was not tested: its system image is not installed, and the disk is nearly full. The emulator and its AVD were removed afterwards.
- [x] 5.2 Run `./gradlew check` and `openspec validate task-sync --strict`, push, and confirm that CI is green.
- [x] 5.3 Manual check against a local Nextcloud 31 in Docker with two throwaway accounts and a shared list (design Test strategy): concurrent edits merged and colliding, a read-only share, and a list unshared with pending changes. Record the result without server details, and remove the container afterwards.
  - Result (Nextcloud 31, SQLite, two throwaway accounts; a temporary JVM check with the task sync engine, not committed; the second account wrote through CalDAV):
    - discovery found the own list and the two lists shared by the second account, the read-write one writable and the read-only one not; the own list that was not chosen was never downloaded, and an unchanged list was skipped;
    - completed here and renamed there merged into the renamed, completed task on the server; completed on both sides was no conflict; renamed differently on both sides became a conflict, and the server kept the other version;
    - a change in the read-only share stayed pending, marked read-only, and the server was unchanged; a share switched to read-only after a local change did the same;
    - a task created here appeared for the second account; a task deleted there while changed here became a conflict;
    - after the list was unshared, it was marked gone, its synced tasks were removed, and the pending change and both conflicts were kept.
  - Note for test setups: Nextcloud grants write access to a share only when the share request contains `<o:read-write/>`; a share without it is read-only, which Kombu reported correctly.
  - The container and its image were removed.
