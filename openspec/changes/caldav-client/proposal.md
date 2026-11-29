# Proposal

## Why

v1 is done. The next phase is the shared shopping list, which replaces the household's proprietary shopping-list app (D12). The meal plan and the chores follow later. Shopping lists live in the household's Nextcloud as shared CalDAV task lists (VTODO), so the phase starts with the CalDAV access that every later change builds on.

Decided with the user for the phase:

- **History and suggestions** come from checked-off items, which stay as completed tasks in the shared list. The whole household sees one history (O13).
- **A starter catalog** of common items with their aisle groups, compiled for Kombu in German and English, learns from use. It is not copied from another app (O14, R6).
- **No import** from the old shopping-list app (O15).
- **Store detection and store order** come after the basic list works, as a change of their own (D17, O20–O22).

Planned changes of the phase:

1. `caldav-client`, this change.
2. Local storage and sync of task lists.
3. The shopping list itself.
4. Suggestions and the catalog.
5. Adding a recipe's ingredients to a list.

Decided with the user for this change:

- **dav4jvm** (MPL-2.0) is used as fixed in the project context, although it is published only through JitPack. JitPack may deliver this one library and nothing else, at a pinned version.
- **ical4j** is used as fixed, with its runtime dependencies.
- **Java 21 bytecode for all modules:** every maintained dav4jvm version (3.0 and later, built on Ktor) is compiled for Java 21. Kombu raises its bytecode level from 17 (design D3 of `project-scaffold`) to 21, instead of using the unmaintained dav4jvm 2.2.1 or a CalDAV client of its own.

## What Changes

- **Build:**
  - JitPack is added as a repository restricted to the group `com.github.bitfireAT`. Gradle resolves dav4jvm 5.0.0 from it, the newest release at least two weeks old.
  - New libraries: dav4jvm, the Ktor client with its OkHttp engine, and ical4j 4.1.1, all with their licenses checked (see Impact).
  - dav4jvm's XML pull parser `xpp3` is kept out of the app's runtime classpath, because Android ships `org.xmlpull.v1` itself and xpp3's license is not clearly compatible with the GPL. It stays available to the JVM tests.
- **New pure module `caldav-client`** (the module layout in the project context already names it). Its `CalDavClient` works with the existing `NextcloudCredentials` and Kombu's `OkHttpClient`:
  - it finds the account's task lists: collections that accept VTODO, with name, color, change tag and whether the account may write to them;
  - it creates a task list;
  - it lists the tasks of a list with their ETags and fetches tasks;
  - it writes a task only if the server still has the version Kombu read (`If-Match`), or only if it does not exist yet (`If-None-Match: *`);
  - it deletes a task the same way.

  A stale version comes back as a conflict, never as an overwrite (R2).
- **`VTodo`** in `caldav-client` reads and writes one task with ical4j. It offers typed access to uid, summary, categories, status, completion time, location, geo position, creation and modification time. Every other property, parameter and component, such as reminders and the fields of other apps, is written back unchanged (R1, R2).
- **New test-support module `test-caldav-server`:** a CalDAV server in memory behind `MockWebServer` with ETags and injectable failures, used by this change's tests and by the later sync tests.

Out of scope:

- Storing tasks on the device, syncing, and any UI. These come in the next changes.
- Sharing lists from the app; sharing stays in Nextcloud for now.
- Calendars with events (VEVENT), which belong to the meal plan.

The change relies on the fixed decisions:

- no own backend, everything in the user's Nextcloud;
- shopping lists as shared CalDAV task lists;
- dav4jvm and ical4j;
- no Google Play Services;
- R1 (what Kombu writes stays readable in Nextcloud Tasks and other clients);
- R2 (no change is lost silently).

## Capabilities

### New Capabilities

- `caldav-tasks`: finding, creating, reading, writing and deleting task lists and tasks on a CalDAV server with conflict detection, and keeping every part of a task that Kombu does not use.

### Modified Capabilities

(none)

## Impact

- `build-logic`: `TARGET_JVM` goes from 17 to 21 for every JVM and Android module. Android's D8 dexes Java 21 bytecode for minSdk 29, and the existing tests, lint and the debug build pass with it.
- `settings.gradle.kts`: the JitPack repository, restricted to one group.
- `gradle/libs.versions.toml`: dav4jvm, Ktor's OkHttp engine, ical4j.
- `ModuleLayer.kt`: `caldav-client` and `test-caldav-server` as pure modules.
- `app`: xpp3 is excluded from the runtime classpath. Nothing else changes before the sync change uses the module.
- **Licenses of the new runtime dependencies:**

  | Dependency | License |
  |---|---|
  | dav4jvm | MPL-2.0 |
  | Ktor, Guava, Caffeine, Groovy, jparsec, commons-lang3, commons-codec | Apache-2.0 |
  | ical4j, threeten-extra | BSD-3-Clause |
  | slf4j | MIT |
  | spotbugs-annotations | LGPL-2.1 |

  All are compatible with GPL-3.0-or-later and free of Google Play Services. xpp3 does not ship (see What Changes).
- **APK size:** ical4j's runtime dependencies add about 10 MB, accepted by the user.
- **F-Droid:** the JitPack dependency may need extra work for a later F-Droid release (O24).
- `CONTRIBUTING.md` and the project context's roadmap.
