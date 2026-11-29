# Tasks

## 1. Build setup

- [x] 1.1 Add JitPack with `exclusiveContent` for `com.github.bitfireAT`, and add dav4jvm 5.0.0, `ktor-client-okhttp` 3.6.0 and ical4j 4.1.1 to the catalog (design D1). Create the pure modules `caldav-client` and `test-caldav-server` with `Module.md`, and register them in `ModuleLayer.kt`. Exclude xpp3 from `app`'s runtime classpath. Update the roadmap line of `openspec/config.yaml` (shopping list next) and `CONTRIBUTING.md` (JitPack, the two modules). Verify that `./gradlew check` and `checkForbiddenDependencies` pass, and that the `app` runtime classpath contains no xpp3.

## 2. Client (`caldav-client`, `test-caldav-server`)

- [x] 2.1 Implement `FakeCalDavServer` (design D4) with tests of its own: PROPFIND, REPORT, PUT, DELETE, MKCALENDAR, ETags, 412, 404, 403, injected failures.
- [x] 2.2 Implement `VTodo` with `ical4j.properties` (design D1, D3). Verify with JUnit 5 round trips of the fixtures in the design, new tasks, completing and reopening, and text that is no iCalendar or holds no VTODO.
- [x] 2.3 Implement `CalDavClient.taskLists` and `createTaskList` with the error mapping (design D2). Verify the spec scenarios "Own and shared lists", "No task list" and "New list", and the failure mapping.
- [x] 2.4 Implement `taskEntries`, `fetchTasks`, `putTask` and `deleteTask`. Verify "Tasks with ETags", "Changed meanwhile", "Address taken" and "Deleted meanwhile", batching above 50, and a PUT answered without ETag. Keep the module's Kover thresholds and write KDoc for the public API.

## 3. Verification

- [ ] 3.1 Run `./gradlew check` and `openspec validate caldav-client --strict`, push, and confirm that CI is green.
- [ ] 3.2 Manual check against a local Nextcloud 31 in Docker with throwaway accounts (design Test strategy). Record the result without server details, and remove the container afterwards.
