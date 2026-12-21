# Design

## Context

The shopping list works on the household's CalDAV task lists:

- **Storage.** Every task is stored on the device as a `tasks` row with its iCalendar versions and a few columns extracted from the shown version (`TaskEntities.kt`). One of these columns is `kind`: `CHORE`, `DONE` or `ONE_OFF`, from design D10 of household-chores.
- **Ticking off.** Ticking off a shopping item applies `TaskEdit.Complete` or `TaskEdit.Reopen` through `TaskRepository.change()`. Adding a name that was bought before applies `TaskEdit.Reuse`. There is no undo for a tick; tapping again reopens the item.
- **Purchase history.** SQL triggers on `tasks` keep the history (`PurchaseTriggers`). They run on every completed task of a shopping list.
- **Writing tasks.** `VTodo` in `caldav-client` already reads and writes `LOCATION` and `GEO`. The household marks helper tasks with `X-KOMBU-DONE` and hides them by `kind`.

Other constraints:

- **Navigation.** It is a Navigation 3 back stack in `KombuApp`. An area root alone on the stack shows the area bar (`backStack.size == 1`). Sheets and dialogs are not routes; each screen draws them itself.
- **Settings.** `AppSection` shows the update channel.
- **Preferences.** They live in Preferences DataStores (`ShoppingPreferences`, `HouseholdPreferences`).
- **HTTP clients.** `release-client` shows how they are built: pure Kotlin, OkHttp, kotlinx.serialization, MockWebServer tests.
- **Gradle.** No dependency on Google Play Services, and no `lifecycle-process`.

See proposal.md for why, and specs `store-detection` and `caldav-tasks` for the behavior.

## Goals / Non-Goals

**Goals:**

- Matching a position to a store is a pure function in a pure Kotlin module, testable without Android or network.
- A store has one identity, the OpenStreetMap element (`node/123`, `way/456`). `store-order` and a later loyalty card change can key their data by it.
- The location is read in exactly one place. It is behind an interface, so tests drive detection with fake positions.

**Non-Goals:**

- No location provider of our own, no Kalman filtering, no indoor positioning. Kombu takes what `LocationManager` gives.
- ~~No disk cache of OpenStreetMap answers.~~ Revised on 2026-12-16 after a test on the phone, see D9: the user chose to keep loaded shops on the device for 30 days.
- No editing of store links beyond linking and unlinking, and no store order in the link yet.

## Decisions

### D1 A pure Kotlin module `osm-client`

The module `osm-client` (plugin `kombu.jvm.library`, like `release-client`) holds three things.

**The query.** `OverpassQuery.shops(bounds)` builds one Overpass QL request:

```
[out:json][timeout:20];nwr["shop"~"^(supermarket|convenience|chemist|bakery|butcher|greengrocer|beverages|organic|deli|frozen_food|farm|department_store|doityourself|hardware)$"](s,w,n,e);out center bb tags;
```

`center` gives the center of ways and relations, and `bb` gives their bounds.

**The client.** `OverpassClient(http: OkHttpClient, endpoint: HttpUrl, userAgent: String)`:

- It POSTs the query (form field `data`) and parses the JSON into `ShopCandidate`. A candidate has an id, a name (`name`, else `brand`), an address (`addr:street` with `addr:housenumber`), a center and a radius.
- Elements without a name and brand are dropped.
- The radius is 40 m for a node. For a way or relation it is half the diagonal of its bounds, clamped to 30–150 m.
- It returns `OverpassResult.Shops`, or `Failure` with a reason: HTTP status, timeout or unreadable answer. Like the other clients, it never throws.
- The user agent is `Kombu/<versionName>`, as Overpass asks clients to identify themselves.

**The matching.** `matchStore(position, accuracy, stores)` is a pure function implementing spec "Matching a position to a store":

- It computes the haversine distance from the position to each store's center.
- A store matches if that distance is at most its radius plus `min(accuracy, 50)`.
- An accuracy over 100 m matches nothing.
- Of several matches, the nearest center wins.

Grid cells come from `GridCell.of(lat, lon)`, with cells of 0.01° latitude × 0.015° longitude. That is about 1.1 × 1 km in Central Europe. The block of 3 × 3 cells around the position goes as one bounding box. This keeps a store at the cell's edge in view and sends no position finer than a cell.

Alternatives:

- **Nominatim search.** It is for addresses, not "all shops in this area". Its policy forbids systematic queries.
- **Bundled offline OSM extracts.** Large, and they must be kept fresh.
- **A tile vector source.** It needs a tile server and a parser for nothing more than shop points.

### D2 Store links are helper tasks in the shared list

A link is a completed VTODO in the list with:

- `SUMMARY` = the store name;
- `X-KOMBU-STORE:<id>` and `X-KOMBU-STORE-LINK:1`;
- `X-KOMBU-STORE-RADIUS:<m>`;
- `GEO` = the center;
- `LOCATION` = "name, street number".

The `data` module derives a new `TaskKind.STORE` from `X-KOMBU-STORE-LINK`, before the other kinds. Like `DONE`, it is hidden:

- `items()`, the category counts and renames, and `Reuse` lookups take only `ONE_OFF` tasks of shopping lists.
- The purchase triggers get `AND (NEW.kind IS NULL OR NEW.kind != 'STORE')`. The migration drops and re-creates them, as `PurchaseTriggers.drop/create` already allows.

New columns are extracted like the chore columns: `storeId`, `storeRadius`, `storeName` (the `LOCATION`), and `storeLat`/`storeLon` (the `GEO`). This lets the detector read linked stores of all shopping lists with one query and no iCalendar parsing. `KombuDatabase` goes from version 9 to 10. The migration adds the columns and re-creates the triggers. Rows get the new columns on their next write or download; no store links exist before this version.

Linking writes a new task via `TaskRepository.create()`, so it is pending until the next sync, offline included. Unlinking deletes every `STORE` task of the list with that `storeId`. Conflicts are the usual task conflicts: a link changed on the server and deleted here comes up like any other task. Read-only lists refuse through the existing `refusal()`.

Alternatives:

- **WebDAV dead properties on the calendar collection.** Sharees usually may not PROPPATCH the owner's collection, and there is no ETag conflict detection.
- **A JSON file in the Nextcloud files.** A second storage, a second sync and second conflicts, and its sharing does not follow the list's.
- **An extra CalDAV list "stores".** The household would have to share and choose another list.

### D3 Recording the store on an item

`TaskEdit.Complete` gets an optional `store: StoreMark?` (id, name with address, center). With a mark, `applyEdit` completes the task and sets:

- `X-KOMBU-STORE`;
- `LOCATION`;
- `GEO`.

`TaskEdit.Reopen` and `TaskEdit.Reuse` clear all three, but only when the task has a readable `X-KOMBU-STORE`. A `LOCATION` or `GEO` that another app wrote without our store property stays: a tick in a store records nothing on such a task, since reopening it would otherwise remove the other app's location (found in the review before the dev tag). The view model passes the visit's store from the detector when it ticks an item off.

The three-way merge treats the three properties like any other. If two members tick the same item in different stores before syncing, a conflict follows; R2 prefers asking over guessing.

### D4 Location through `LocationManager` behind an interface

`interface LocationSource { suspend fun current(): Fix? }`, where `Fix(lat, lon, accuracyMeters)`.

The Android implementation calls `LocationManagerCompat.getCurrentLocation` with a 15 s timeout. It picks the first enabled provider of `fused` (API 31+), `network` and `gps`. It returns `null` without the precise permission, when no provider is enabled, or on timeout.

Nothing is cached. The fix lives only in the detector's memory until the next one.

Permissions in the manifest: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`. Android 12+ requires asking for both, and lets the user grant only approximate. There is no `ACCESS_BACKGROUND_LOCATION`.

### D5 One app-scoped `StoreDetector`

`StoreDetector` lives in `AppContainer`. It owns the visit as a `StateFlow<Visit>`:

- the store;
- its source: detected, chosen, or "not in a store";
- the nearby stores;
- whether the lookup failed.

It also has a `SharedFlow<Arrival>`.

**Inputs:**

- the preferences: on, agreed host, server;
- the linked stores: a `Flow` over `STORE` rows of shopping lists;
- `detect(arrival: Boolean)`.

**Triggers.**

- `KombuApp` calls `detect(arrival = true)` from a `LifecycleStartEffect` of the activity, on start and on return to the foreground.
- The shopping list screen calls `detect(arrival = false)` once a minute while it is started (`repeatOnLifecycle(STARTED)`).
- Nothing runs when the activity is stopped. That is the "foreground only" rule, without `lifecycle-process`.

**Steps of a detection:**

1. If detection is off, nobody agreed for the current host, or there is no precise permission: stop.
2. Get a fix.
3. Match it against the linked stores and the cached OSM shops of its 3×3 block, and update the visit, so that a linked store never waits for Overpass.
4. If the block is not in the cache, take it from the stored blocks (D9); otherwise, if no request for it failed less than five minutes ago, ask Overpass. Then match again.
5. Update the visit. A new store, or "no store" after a store, ends the old visit; a choice or "Not in a store" holds until then.
6. When `arrival` is true and the matched store is linked and has not yet opened a list in this visit, emit `Arrival(store, listId)`.

The cache is an in-memory map of block → shops, limited to 9 blocks and dropped with the process, in front of the stored blocks of D9. It belongs to one server: another address clears it and the five-minute back-offs, so the next lookup asks the new server. When the position's block is missing, because its lookup failed, step 3 uses the shops of the cached neighbouring blocks that lie in the position's block; those blocks overlap it (both found in the review before the dev tag).

### D6 Opening the list on arrival, only on a quiet screen

`KombuApp` collects `Arrival`. It acts only when:

- `backStack.size == 1` and the top is an area root;
- the `BusyScreens` counter is zero.

Then it sets the open list in `ShoppingPreferences`, replaces the stack with `Route.ShoppingList` as an area switch does, and shows the message through the app snackbar host. If the screen is busy, the arrival is dropped for this visit; the user is mid-task.

The list to open (spec "Which list opens") is the open list if it is linked to the store, else the one whose link was created last (the link's `CREATED`, else its local id).

`BusyScreens` is a small counter in `KombuDependencies`. The composable `BusyWhile(active: Boolean)` increments it while active. Every `ModalBottomSheet` and dialog on an area root calls it: item details, the store sheet, the chore sheet, the tag sheet, the plan's event sheet, and the confirm dialogs. Task 4.2 lists them from a search for `ModalBottomSheet` and `AlertDialog`. Tests per area check that an arrival does not switch while a sheet is open.

Alternative: switching at any time and letting sheets save on close. Rejected, because the chore sheet and dialogs drop unsaved input, and a screen change the user did not ask for is confusing.

### D7 Preferences and consent

A DataStore `stores` (`StorePreferences` in `data`) holds:

- `enabled`;
- `endpoint` (default `https://overpass-api.de/api/interpreter`);
- `agreedHost`;
- `hintAnswered`.

Consent is valid only when `agreedHost` equals the current endpoint's host, so a new server asks again. Write failures are caught as in `HouseholdPreferences`, with an in-memory value for the session.

### D8 UI

**Settings, section "App".**

- A switch "Store detection" with a hint line.
- Turning it on shows a dialog naming the host and the rounded position, then runs `RequestMultiplePermissions(FINE, COARSE)`.
- The result decides the hint: "only approximate", "denied", or nothing.
- Below the switch is a text field for the server, checked to start with `https://` and to parse as a URL.

**Shopping list.**

- Above the items, a one-line `StoreLine`: a store icon, the name and address, a link mark, or "Choose store".
- `StoreHint` is a card like the household swipe hint.
- **`StoreSheet`** is a `ModalBottomSheet`. It contains:
  - the stores near the last fix: linked stores first, then by distance, with the distance shown;
  - "Not in a store";
  - "Link to <list>" or "Remove link", depending on whether the store is linked to the open list;
  - the failure line when the lookup failed;
  - "© OpenStreetMap contributors" when OSM shops are shown.
- Without a fix (approximate permission or no fix yet), the sheet lists the linked stores of the open list and the shops of the last block, if any.

All texts are in `values/` and `values-de/` (R5). Distances are formatted through the locale.

### D9 Offline behaviour and failure modes

| Situation | Behaviour |
|---|---|
| No network | Linked stores are still detected from their stored `GEO`; OSM shops are missing; linking and ticking work and sync later. |
| Overpass busy (429, 502, 503, 504) or timeout | Up to two more tries within the lookup (D11); then as an error. |
| Overpass error, or still busy after the tries | `Failure`; no cache entry; no new request for that block for 5 minutes; the sheet says shops could not be loaded. Blocks stored earlier still work (D11). |
| No fix within 15 s, provider off | The visit keeps its store until the next fix; no error shown. |
| Approximate permission only | No detection; "Choose store" works with linked stores. |
| Permission revoked in system settings | `current()` returns `null`; the switch shows the "denied" hint on the next visit to the settings. |
| Store link conflict | The existing conflict screen of the shopping list. |
| Older Kombu on another phone | It shows store links as done items (see Risks). |

### D11 Busy servers and stored shops

Found on the phone on 2026-12-16: the store sheet said that nearby shops could not be loaded. The public server answered `502` ("at capacity, retry with exponential backoff") and, when it answered, took 44 s, longer than the 30 s read timeout of the shared client. The user chose two measures.

**Tries.** `OverpassClient` takes the pauses between tries, by default 2 s and 6 s, and a suspending `pause` for tests. It tries again on `429`, `502`, `503`, `504` and on an `IOException` (timeouts included), at most twice. A `Retry-After` in seconds replaces the pause when it is at most 30 s; a longer one ends the tries. Other errors and unreadable answers are not tried again. `OverpassShopSource` derives its own client from the shared one, with a read timeout of 60 s.

**No waiting for a linked store.** `detect` matches and updates the visit before the lookup, then once more after it (D5 steps 3 and 4). A linked store shows in the store line at once, also while the server is slow. The arrival waits for the second update, unless the block was known already: in a bakery 40 m from a linked market, the market matches first and the bakery only once its block is loaded, and opening the market's list would be wrong. With stored blocks, the usual stores open their list at once. For the same reason the first update marks the visit `pending`: `StoreDetection.currentStore()` and `ticked()` ignore a pending store, so a tick records no store and teaches no order until the lookup ended. A store the user chooses is never pending. A lookup that does not end, because the screen that asked went away, leaves a detected visit without a store rather than with a guess; the visit itself goes on, so the next detection, which reads a position at once, continues it with its number, its arrival and a choice or "Not in a store". Choosing the store the last position matched also keeps a detected visit that shows no store, as after such a cancel; after "Not in a store" it starts a new visit, as store-order design D4 says (found in the review before the dev tag).

**Stored blocks.** `ShopBlockStore` keeps the shops of a block on the device, keyed by the server and the block:

- `FileShopBlockStore` writes one JSON file in `noBackupFilesDir`, so no backup carries it. It holds the server's address and, per block, the time it was loaded and its shops; it is read once and written whole through a temporary file.
- A block older than 30 days counts as missing and is dropped on the next write. At most 200 blocks are kept, the oldest go first.
- Another server's address in the file counts as an empty store; the next write starts afresh for the new server.
- `StoreDetection.turnOff()` sets the switch off and deletes the file, under `NonCancellable`, so leaving the settings does not stop it; both places in the settings that turn detection off call it. `StoreDetector.forget()` does not wait for the detector's mutex, since a lookup may hold it for minutes: it raises a generation counter, clears the visit and deletes the file. A detection takes the counter at its start; it asks Overpass and reads kept blocks only while the counter is unchanged, and checks it inside every update of the visit, so a forget between the check and the write cannot be overwritten, and before it emits an arrival; the store checks it under its own lock when it writes. The next detection clears the memory. A detection while the switch is off deletes the file too, in case the process ended between the two (found in the review before the dev tag).

The detector looks into its memory first, then into the stored blocks, then asks Overpass, and stores every answer.

**Found in the review before `v0.2.0-dev.31`** (task 7.9):

- A visit also ends after an hour without a position or an answer (`VISIT_GAP_MILLIS`), since the process, and with it the visit, may live on in the background until the next day's trip to the same store; its arrival and its learning start anew. Every detection checks this first, also one that then reads no position, so yesterday's store records no tick today.
- A choice or "Not in a store" keeps the last position as the place of the answer, if it is at most two minutes old; otherwise the first position within two minutes after the answer becomes its place, and an answer given before any position goes on with that one, as after the hour without a position. A later first position goes the usual way. A position that matches the chosen store continues its visit wherever in the store it is, and a fix too inaccurate to match any store leaves an answer as it is. Within 20 m of the place, a fixed distance that no inaccurate fix widens, the answer holds whatever the shops loaded later match there: after a lookup that ran while the user answered, or one repeated after a failure or a cancel. Such a position keeps the store matched before, so that the next position away from the place goes the usual way and the shop next door ends the answer. Only after "Not in a store" does it take its match, and only a match from loaded shops when none could be had at the place before: because the shops were not known yet (the visit marks such a position as blind) or the answer had no place. A choice is continued by its own store instead. A fix too inaccurate to match opens no list and changes nothing the visit knows.
- The arrival checks the quiet screen once more after reading the lists, right before it switches.
- The agreement question after a new server follows from the stored state (on, but not agreed for the current host), not from the screen: the settings and the store line in the shopping list ask it while that holds, and cancelling turns detection off.
- Turning detection off forgets the time of the last position, so turning it on again reads one at once.
- Sorting ignores a pending store as ticks do.

Alternatives:

- Falling back to another public server: the agreement names one host, and the other public servers failed that day too.
- Keeping blocks only in memory, as before: every restart and every new day at the same supermarket would depend on the public server again.

The privacy limit of spec "No positions are kept" changes knowingly: the stored blocks are a coarse record (about 3 × 3 km) of places the user has been in the last 30 days. They stay on the device, outside backups, and go when detection is turned off.

### D10 Test strategy

**JVM (`osm-client`):**

- query building for a block;
- parsing fixtures: node, way with `center`/`bounds`, missing name with brand, no name and no brand;
- the radius rules and the matching edge cases (accuracy 50/100 m, ties, empty);
- `GridCell` at negative coordinates and at the antimeridian, clamped;
- MockWebServer for 200, 429, 504, timeouts and bad JSON, and that the request body holds only block bounds.

These must meet the module's coverage threshold like the other pure modules.

**JVM (`caldav-client`):** the store properties as in spec `caldav-tasks` (write, read, clear, unreadable id kept).

**Robolectric (`data`):**

- `STORE` rows are hidden from items, categories, history and `Reuse`;
- link and unlink, including duplicates and read-only refusal;
- tick with a store, and reopen or reuse clearing it;
- a foreign `LOCATION` kept;
- migration 9 → 10 with the re-created triggers;
- `StorePreferences` consent per host.

**Robolectric (`app`), with a fake `LocationSource` and a fake shop source:**

- the settings flow, with permissions granted, approximate or denied through Robolectric's shadow;
- the hint;
- the store line and sheet: choose, "Not in a store", link, unlink, read-only, failure line, attribution;
- once-a-minute detection while the list is started, and none when stopped;
- arrival opening the list, once per visit, not while busy, with several lists linked.

**Device check:**

- a real visit to a supermarket with the Pixel: GPS indoors, accuracy, the radius;
- Android's precise/approximate dialog;
- TalkBack on the store line and sheet;
- the dark theme.

## Risks / Trade-offs

- **[Indoor GPS is often worse than 50 m, so detection may come late or not at all]** → The `fused`/`network` providers use Wi-Fi where the system offers them. The 100 m cutoff and the radius come from the bounds of the building. The device check measures it, and the numbers are constants in one place to tune.
- **[The public Overpass server is rate limited or down]** → At most one request per block of 3 × 3 cells in 30 days, two more tries when it is busy, none for 5 minutes after a failure. Stored blocks and linked stores need no network, and the server is configurable. On 2026-12-16 the public server answered `502 at capacity` for minutes and took 44 s for one answer; two other public servers failed too (D11).
- **[OSM data gaps: a store without a name or with the wrong position]** → The user can choose another store. Fixing the map is out of scope; the attribution invites it.
- **[Older Kombu versions show store links as done items, in suggestions and history]** → All household phones follow the dev channel and update together. The tag message and the status doc say so. A link is a harmless completed task elsewhere (R1).
- **[A conflict when two members tick the same item in different stores]** → Rare. It goes to the existing conflict screen rather than one store silently winning.
- **[Privacy: the household sees where each item was bought]** → This is the purpose the maintainer chose (O20). Only the store's position is written, never the person's. Detection is off by default.
- **[The busy counter misses a sheet, so an arrival closes it]** → Tests per area, plus the rule that arrivals act only on area roots. A missed sheet loses at most the sheet's unsaved input, and only on return to the foreground in a linked store.

## Migration Plan

- Database 9 → 10: new nullable columns on `tasks`, and the purchase triggers dropped and re-created. There is no backfill; store links cannot exist before.
- New DataStore `stores`, with defaults "off" and the public server.
- Rollback: an older APK cannot open the version 10 database without a destructive fallback. This is the same as every database change so far; dev releases move forward only.

## Open Questions

- The exact shop types may grow after the device check (for example `kiosk` or `pet`). That only changes the query constant.
- Whether the default server should be `overpass-api.de` or another public instance. It is a single default in `StorePreferences`, and the user can change it.
