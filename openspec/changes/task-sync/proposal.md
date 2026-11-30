# Proposal

## Why

The shopping list lives in the household's Nextcloud as shared CalDAV task lists (fixed decision D3). `caldav-client` gives Kombu access to them, but only online, one request at a time. The shopping list must work in the supermarket without network, and several people tick off items on the same list at the same time. This change keeps the chosen task lists on the device and syncs them both ways, as `recipe-sync` does for recipes. It is the second of the five planned changes of the phase. The shopping list itself builds on it.

Decided with the user for this change:

- **Chosen lists only.** Each person chooses on their device which task lists Kombu uses, and can create a new one. Other task lists of the account, such as private to-dos, are neither downloaded nor touched. The choice is stored on the device.
- **Merge per property.** When the same task was changed on the device and on the server, Kombu compares both with the last synced version, property by property. Changes to different properties are both kept. Only when the same property was changed differently on both sides does the user decide. The same change on both sides, such as both ticking off an item, is no conflict.
- **All tasks, completed ones too.** Completed tasks are the history for suggestions (O13). How long they are kept is decided by the change for suggestions and the catalog.

## What Changes

- **Local task lists and tasks** in Kombu's Room database:
  - every chosen list with its name, color, change tag and whether the account may write to it;
  - every task of those lists as its last synced iCalendar text, its ETag and a pending local version.

  The database grows from version 2 to 3 with a migration that keeps all recipe data. Nothing is destroyed on migration (R2).
- **Choosing lists:** the account's task lists are listed from the server; the user picks lists to use, creates a new list, or stops using one. Stopping to use a list with pending changes needs the user's confirmation.
- **Offline editing of tasks:** create a task with a summary and categories, change its summary and categories, complete and reopen it, and delete it, all without network. A task keeps at most one pending change. Every property Kombu does not use is kept, because a local version is always the last synced text with Kombu's properties replaced (R1, R2).
- **Task sync**, run with the recipe sync, by the same triggers and behind the same lock:
  - **Pull:** a list whose change tag is unchanged is skipped. Otherwise new and changed tasks are downloaded by ETag, and tasks deleted on the server are removed locally.
  - **Push:** creates, changes and deletes are sent only with the expected ETag. A server version that moved meanwhile is merged property by property, and a real conflict is kept for the user.
  - **Problems:** a list shared read-only refuses writes; the change stays pending, marked read-only, and Kombu does not offer edits there. A task gone on the server while changed here becomes a conflict. A list gone from the account keeps its pending changes until the user decides.
- **Conflict resolution** in the data layer: keep mine or take the server's, for both-changed and deletion conflicts. The conflict screen comes with the shopping list.
- **Logout** also deletes the local task lists, and its confirmation counts their pending changes as well.
- **Task sync status:** time of the last successful task sync, the current problem, and counts of pending changes and conflicts, for the shopping list's screens.

Out of scope:

- Any screen: the list picker, the shopping list, the conflict view and the task sync status in the UI. They come with the shopping-list change, which uses this data layer.
- Incremental sync with `sync-collection` (sync tokens); the change tag plus the ETag listing is enough for household lists.
- Sharing lists from the app; sharing stays in Nextcloud.
- Suggestions, the catalog, aisle groups and keeping completed tasks for a limited time.
- Editing recurrence, reminders, due dates or any other property beyond summary, categories and completion. They are kept, not edited.
- Calendars with events (VEVENT), which belong to the meal plan.

The change relies on the fixed decisions:

- no own backend, everything in the user's Nextcloud;
- shopping lists as shared CalDAV task lists (D3, D12);
- dav4jvm and ical4j, through `caldav-client`;
- no Google Play Services.

It also relies on these design rules:

- R1: what Kombu writes stays readable in Nextcloud Tasks and other clients, since unknown properties survive;
- R2: no change is lost silently: compare-before-write, merge only where both changes survive, conflicts for the user;
- R5: no user-visible text in this change; the app maps problems to string resources when it shows them.

## Capabilities

### New Capabilities

- `task-sync`: keeping the chosen CalDAV task lists and their tasks on the device, editing tasks offline, and syncing both ways with per-property merge and conflicts for the user.

### Modified Capabilities

- `nextcloud-account`: logout also deletes the local task lists and counts their pending changes in the confirmation.

## Impact

- `data`:
  - the Room entities, DAOs and the migration 2 → 3;
  - `TaskRepository` for choosing lists, local edits, conflict resolution and status;
  - the logout cleanup.
- `sync`:
  - `TaskSyncEngine` with pull, push and the per-property merge;
  - `SyncWorker` runs the task sync after the recipe sync;
  - `SyncControl` gets no new triggers.
- `app`: `AppContainer` creates the `CalDavClient` with Kombu's `OkHttpClient` and wires `TaskRepository` and the engine. There is no new UI.
- Module dependencies: `data` and `sync` depend on `caldav-client`. Its ical4j and dav4jvm now ship in the APK; the size was accepted with `caldav-client`.
- **Device test:** this is the first change that runs ical4j and dav4jvm on Android. An instrumented test runs the task sync on the emulator against the fake CalDAV server, to find classes missing on Android before the shopping list depends on them.
- **New test-only dependencies:**
  - `androidx.test:runner` and `androidx.test.ext:junit`, Apache-2.0;
  - both are free of Google Play Services and compatible with GPL-3.0-or-later;
  - neither ships in the APK.

  There is no new runtime dependency.
- The quality gates stay as they are. `sync` keeps its threshold of 80 % lines and 70 % branches, `data` the same.
