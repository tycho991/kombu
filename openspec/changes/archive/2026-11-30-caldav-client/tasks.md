# Tasks

## 1. Build setup

- [x] 1.1 Add JitPack with `exclusiveContent` for `com.github.bitfireAT`, and add dav4jvm 5.0.0, `ktor-client-okhttp` 3.6.0 and ical4j 4.1.1 to the catalog (design D1). Create the pure modules `caldav-client` and `test-caldav-server` with `Module.md`, and register them in `ModuleLayer.kt`. Exclude xpp3 from `app`'s runtime classpath. Update the roadmap line of `openspec/config.yaml` (shopping list next) and `CONTRIBUTING.md` (JitPack, the two modules). Verify that `./gradlew check` and `checkForbiddenDependencies` pass, and that the `app` runtime classpath contains no xpp3.

## 2. Client (`caldav-client`, `test-caldav-server`)

- [x] 2.1 Implement `FakeCalDavServer` (design D4) with tests of its own: PROPFIND, REPORT, PUT, DELETE, MKCALENDAR, ETags, 412, 404, 403, injected failures.
- [x] 2.2 Implement `VTodo` with `ical4j.properties` (design D1, D3). Verify with JUnit 5 round trips of the fixtures in the design, new tasks, completing and reopening, and text that is no iCalendar or holds no VTODO.
- [x] 2.3 Implement `CalDavClient.taskLists` and `createTaskList` with the error mapping (design D2). Verify the spec scenarios "Own and shared lists", "No task list" and "New list", and the failure mapping.
- [x] 2.4 Implement `taskEntries`, `fetchTasks`, `putTask` and `deleteTask`. Verify "Tasks with ETags", "Changed meanwhile", "Address taken" and "Deleted meanwhile", batching above 50, and a PUT answered without ETag. Keep the module's Kover thresholds and write KDoc for the public API.

## 3. Verification

- [x] 3.1 Run `./gradlew check` and `openspec validate caldav-client --strict`, push, and confirm that CI is green.
- [x] 3.2 Manual check against a local Nextcloud 31 in Docker with throwaway accounts (design Test strategy). Record the result without server details, and remove the container afterwards.
  - Result (Nextcloud 31.0.14, SQLite, two throwaway accounts, a temporary JVM check that was not committed):
    - the own task list, a list created by Kombu and a list shared read-only by the second account were found, the shared one as not writable;
    - an events-only calendar and the default calendar were left out;
    - a task was created, listed and fetched with the same ETag, then completed;
    - a stale ETag and a taken address gave `Conflict`, and a deleted task `Gone`;
    - wrong credentials gave `Unauthorized`.
  - Finding: Nextcloud answers `404`, not `403`, to every write into a read-only share, even for a task the account can read. The user chose a new `WriteResult.ReadOnly`, found through the list's privileges (design D2, spec scenario "Read-only list"). The fake server now answers like Nextcloud. Rerun against the server: create, change and delete in the shared list gave `ReadOnly` and left it unchanged.
  - The Nextcloud Tasks web app showed the task written by Kombu with its summary, its category, completed and at 100 %.
  - The container and its image were removed.
