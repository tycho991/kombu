# Tasks

## 1. Module osm-client

- [x] 1.1 Create the pure Kotlin module `osm-client` (plugin `kombu.jvm.library`, in `settings.gradle.kts` and the pure layer of `ModuleLayer.kt`; README and CONTRIBUTING.md keep no module list) with `GridCell`, the 3 × 3 block bounds, `StoreId` (`node/…`, `way/…`, `relation/…`, parsed and printed) and `matchStore()` with the radius and accuracy rules of design D1, all with KDoc. Verify with JVM tests: cells at negative coordinates and near the antimeridian, ids round-trip and reject `somewhere`, matching at accuracy 50 m and 100 m, ties won by the nearest center, nothing for an empty list; `./gradlew :osm-client:test :osm-client:check` green including its coverage threshold.
- [x] 1.2 Add `OverpassQuery.shops()` and `OverpassClient` (OkHttp POST, user agent, kotlinx.serialization parsing into `ShopCandidate` with name or brand, address, center and radius; `OverpassResult.Shops`/`Failure`, never throwing). Verify with fixtures and MockWebServer: node, way with `center` and `bounds`, brand without name, element without both dropped, 200, 429, 504, timeout, unreadable JSON, and a request body that holds the block's bounds and no finer coordinate; `./gradlew :osm-client:check` green.

## 2. CalDAV properties

- [x] 2.1 Add to `VTodo` the store of a task (`X-KOMBU-STORE`), the link marker (`X-KOMBU-STORE-LINK`), the radius (`X-KOMBU-STORE-RADIUS`) and a function that clears the store together with `LOCATION` and `GEO` (spec `caldav-tasks` "Store of a task" and "Store link entries"), with KDoc. Verify with the scenarios of both requirements as JVM tests in `caldav-client`, plus that other properties stay unchanged; `./gradlew :caldav-client:check` green.

## 3. Data

- [x] 3.1 Add `TaskKind.STORE` and the columns `storeId`, `storeRadius`, `storeName`, `storeLat`, `storeLon`, extracted from the shown version. Migrate `KombuDatabase` 9 → 10, which adds the columns and re-creates the purchase triggers so they skip `STORE` rows (design D2). Leave store links out of `items()`, the category counts, category renames and removals, and `Reuse` lookups. Verify with Robolectric tests:
  - the migration test from 9 to 10;
  - a downloaded store link appears in none of the items, categories, purchase history or suggestions (spec "Store links are not items").
- [x] 3.2 Add linking and unlinking to the task repository, and a flow of the linked stores of all shopping lists (design D2). Verify with Robolectric tests:
  - linking offline creates a pending completed task with the spec's properties;
  - unlinking deletes every duplicate of the store in the list;
  - a read-only list refuses both;
  - a synced link of another member appears in the flow.
- [x] 3.3 Let `TaskEdit.Complete` carry an optional store and record it; let `Reopen` and `Reuse` clear a store that Kombu recorded (design D3). Verify with Robolectric tests for the spec "The store on ticked items":
  - ticked in a store;
  - ticked without a store;
  - ticked again;
  - bought again by name;
  - a `LOCATION` from another app without `X-KOMBU-STORE` is kept.
- [x] 3.4 Add `StorePreferences` on a DataStore `stores` with `enabled`, `endpoint` (public default), `agreedHost` and `hintAnswered`, catching write failures like `HouseholdPreferences` (design D7). Wire it in `AppContainer`. Verify with Robolectric tests:
  - defaults;
  - persistence;
  - consent valid only for the agreed host;
  - a changed endpoint needs agreement again;
  - a failed write holds for the session.

## 4. Detection

- [x] 4.1 Add `LocationSource` with the `LocationManager` implementation (providers `fused`, `network`, `gps`; 15 s timeout; `null` without precise permission). Declare `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` and no background location. Add the app-scoped `StoreDetector` with the visit, the in-memory block cache and the five-minute back-off after a failed lookup (design D4, D5). Verify with JVM or Robolectric tests on fake locations and a fake shop source, covering "Position only while Kombu is open", "Finding the store" and "Limits of the lookup":
  - nothing is read when detection is off, without agreement or without permission;
  - a linked store is detected without network;
  - an OSM shop is detected;
  - one lookup per block per run, and none within five minutes of a failure;
  - "Not in a store" and a choice hold until another store or no store is matched;
  - an arrival only for a linked store, once per visit.
- [x] 4.2 Add `BusyScreens` and `BusyWhile`. Call `BusyWhile` in every `ModalBottomSheet` and dialog shown on an area root; list them from a search for `ModalBottomSheet` and `AlertDialog` in `app/src/main`. In `KombuApp`, call `detect(arrival = true)` from a `LifecycleStartEffect`, and open the arrival's list on a quiet area root with the message, choosing among several linked lists as the spec says (design D6). Verify with Robolectric tests for the specs "Opening the list of a linked store", "Opening only on a quiet screen" and "Which list opens":
  - arriving on the recipe list;
  - once per visit;
  - the recipe editor open;
  - an item details sheet and a chore sheet open;
  - several lists linked;
  - no switch while Kombu stays in the foreground.

## 5. Screens

- [x] 5.1 In the settings section "App", add the switch "Store detection" with its hint, the agreement dialog naming the host, the permission request, the hints for approximate and denied location, and the server field that accepts only `https` (design D8). Add every text in `values/` and `values-de/`. Verify with Robolectric tests for the scenarios of "Turning store detection on", "Without precise location", "Turning store detection off" and "OpenStreetMap server", with permissions granted, approximate or denied through the shadow application.
- [x] 5.2 In the shopping list, add the one-time hint, the store line ("Choose store" without a store, the name and address, the mark when linked), and detection once a minute while the list is started. Add the texts in English and German. Verify with Robolectric tests for "Hint in the shopping list" and "The store in the shopping list", and that no position is read while the activity is stopped.
- [x] 5.3 Add the store sheet with:
  - nearby and linked stores in the spec's order, with distances;
  - "Not in a store";
  - link and unlink to the open list, with no actions on a read-only list;
  - the failure line;
  - "© OpenStreetMap contributors".

  Pass the visit's store when the shopping list ticks off an item, and add the texts in English and German. Verify with Robolectric tests for the scenarios of "The store sheet", "The store of a visit", "Linking a store to a list", "Links in a read-only list" and "Ticked in a store" through the screen.

## 6. Checks

- [x] 6.1 Run `./gradlew build` (tests, coverage thresholds, detekt, ktlint, Android Lint, warnings as errors). Verify that it is green, and that CI is green on the pushed commit.
- [ ] 6.2 With the maintainer, check on the phone and note the results in this task:
  - turning detection on with the precise or approximate system dialog;
  - a real supermarket visit: is the store detected, how accurate is the position, and how long does it take;
  - a wrong store corrected in the sheet;
  - linking a list and opening Kombu again at the store;
  - an item ticked there, shown in Nextcloud Tasks with its location;
  - TalkBack on the line and the sheet;
  - the dark theme.

## 7. Review fixes

- [x] 7.1 From the review findings left open at `v0.2.0-dev.26`: the block cache belongs to one server and is cleared with its back-offs when the address changes, and a cell whose lookup failed is matched against the shops of the cached neighbouring blocks that lie in its block (spec "OpenStreetMap server", "Limits of the lookup"). Verify with `StoreDetectorTest` for a changed server and for walking into a cell that cannot be loaded, and `./gradlew build` is green.

- [x] 7.2 After the test on the phone on 2026-12-16 ("nearby shops could not be loaded"; the public server answered `502 at capacity` or took 44 s): `OverpassClient` tries again up to twice on a busy server or a timeout, with growing pauses and `Retry-After` up to 30 s, and `OverpassShopSource` reads for up to 60 s; `detect` updates the visit before the lookup, and an arrival waits for the shops of the block (design D11; spec "A linked store before the lookup", "Trying a busy server again"). Verify with `OverpassClientTest` for `502` then shops, `429` with `Retry-After`, a too long `Retry-After`, a timeout, and no tries on `500` or an unreadable answer; and with `StoreDetectorTest` that a linked store shows while the lookup still runs and its list opens after it, and that a bakery next to a linked market opens no list.
- [x] 7.3 Keep loaded shops on the device (design D11; spec "No positions are kept", "Limits of the lookup"): `ShopBlockStore` with `FileShopBlockStore` in `noBackupFilesDir`, per server, 30 days, at most 200 blocks; the detector reads it before asking and writes every answer; `StoreDetection.turnOff()` deletes it, and so does a detection while the switch is off; the agreement says that found shops stay on the device for 30 days. Verify with JVM tests of the store (round trip, expiry, limit, other server, unreadable file, delete), `StoreDetectorTest` for "Known place after a restart" and "Shops deleted on turning off", a Robolectric test of the settings switch, and `./gradlew build` is green.
- [x] 7.4 Fix the important findings of the review at level high over 7.2 and 7.3: turning detection off waits for no lookup and finishes when the settings close, and a running lookup keeps and shows nothing afterwards; a tick while the shops around still load records no store and teaches no order (design D11; spec "A linked store before the lookup", "No positions are kept"). Verify with `StoreDetectorTest` for forgetting and choosing during a lookup, `StoreOrderLearningTest` for a tick while loading, and `./gradlew build` is green.
- [x] 7.5 Fix the important findings of the review at level high over 7.4: a detection takes the generation at its start and checks it inside every update of the visit and before an arrival; a lookup that does not end counts as failed and the next detection reads again (design D11). Verify with `StoreDetectorTest` for turning off while a detection waits for the position, and for a cancelled lookup, and `./gradlew build` is green.
- [x] 7.6 Fix the important findings of the review at level high over 7.5: a detection that was waiting for the position when detection was turned off asks the server nothing; a lookup that does not end leaves the visit without a store instead of making the provisional one count (design D11; spec "No positions are kept"). Verify with `StoreDetectorTest` for both, and `./gradlew build` is green.
- [x] 7.7 Fix the important finding of the review at level high over 7.6: a cancelled lookup clears only the store of a detected visit and keeps the visit, so "Not in a store", the arrival and the learned places of the visit hold (design D11). Verify with `StoreDetectorTest` for the visit number after a cancel and for "Not in a store" after a cancel, and `./gradlew build` is green.
- [x] 7.8 Fix the important findings of the reviews at level high over 7.7 and over the first fix: choosing the store the last position matched keeps a detected visit that shows no store, as after a cancelled lookup, so the learned places of the visit hold; after "Not in a store" it starts a new visit (design D11; store-order design D4). Verify with `StoreDetectorTest` for both, and `./gradlew build` is green.
- [x] 7.9 Fix the findings of the review at level high over `v0.2.0-dev.25..61dfcbb` with nits and older bugs (design D11, "Found in the review before `v0.2.0-dev.31`"; spec "The store of a visit", "Agreeing again after a new server", "A linked store before the lookup", "Opening only on a quiet screen"): a visit ends after an hour without a position; a lookup that ends after a choice or "Not in a store" keeps the visit; the arrival checks the quiet screen again before it switches; the agreement after a new server is asked from the stored state in the settings and the shopping list; turning off forgets the time of the last position; sorting ignores a pending store; the store sheet takes its separator from the resources. Verify with `StoreDetectorTest`, `StoreOrderLearningTest`, Robolectric tests of the settings and the store line, and `./gradlew build` is green; the arrival's second check has no test, since Robolectric cannot open a screen between the two reads it guards.
- [x] 7.10 Fix the important findings of the review at level high over 7.9: every detection ends a visit whose last position is an hour old, also when it then reads none; a choice from before a lookup in another shop goes the usual way (design D11). Verify with `StoreDetectorTest` for a detection without a fix the next day and for a choice from before the lookup, and `./gradlew build` is green.
- [x] 7.11 Fix the important findings of the review at level high over 7.10: an answer holds at its place whatever shops load there later, also after a failed or cancelled lookup; an answer counts as activity for the hour; an answer after the hour goes on with the first position (design D11; spec "The store of a visit"). Verify with `StoreDetectorTest` for each, and `./gradlew build` is green.
- [x] 7.12 Fix the important findings of the review at level high over 7.11: the place of an answer is a fixed 20 m that the fix's accuracy does not widen, also without accuracy; a position held at the place keeps the store matched before; an answer without a recent position takes the first position after it as its place (design D11). Verify with `StoreVisitTest` for each, and `./gradlew build` is green.
- [x] 7.13 Fix the important findings of the review at level high over 7.12: a position in the chosen store continues its visit wherever in the store; a position held at the place takes the match when none was known there; a fix too inaccurate to match leaves an answer as it is; only a position within two minutes of an answer without a place becomes its place (design D11). Verify with `StoreVisitTest` and `StoreDetectorTest`, and `./gradlew build` is green.
- [x] 7.14 Fix the important findings of the review at level high over 7.13: a position held at the place takes its match only after "Not in a store" and only when the shops were not known before, so a choice ends in the nearer shop and a jittered match is not taken; a fix too inaccurate to match opens no list (design D11). Verify with `StoreVisitTest`, and `./gradlew build` is green.
- [x] 7.15 Fix the important findings of the review at level high over 7.14: "Not in a store" takes only a match from loaded shops, also when the answer had no place, and a fix too inaccurate to match leaves the blind mark as it is (design D11). Verify with `StoreVisitTest`, and `./gradlew build` is green.
- [x] 7.16 Fix the important finding of the review at level high over 7.15 that touches a plain trip: "Not in a store" without a place takes the match of its first position, whatever an older position elsewhere matched (design D11). Rejected: a jittered match at the place after a blind position in a neighbouring cell within 20 m of the place, since that needs a cell border at the place and a step back, and guarding it needs another mark on the visit for this alone. Verify with `StoreVisitTest`, and `./gradlew build` is green.
- [x] 7.17 Fix the important finding of the review at level high over 7.16: while the shops of the first position after such an answer load, the answer has no match yet, so the position after the lookup takes the match (design D11). Verify with `StoreVisitTest`, and `./gradlew build` is green.

## Workflow follow-up

- Review the change at level high before the next dev tag, as AGENTS.md requires.
- Archive `store-detection` after the maintainer's approval, creating the main spec `store-detection` and syncing `caldav-tasks`.
- Update the status doc "Kombu – Projektstatus"; the maintainer carries the O20–O22 decisions into the leading planning spec.
- Plan the follow-up `store-order` on the same store identity; loyalty cards are planned anew later.
