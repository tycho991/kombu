# Design

## Context

See proposal.md for the motivation and the maintainer's decisions. What the plan builds on:

- **`caldav-client` handles tasks only.**
  - `CalDavClient` finds collections whose component set contains VTODO, creates task lists with MKCALENDAR, lists ETags with a calendar-query REPORT, fetches with calendar-multiget, and writes with `If-Match` or `If-None-Match: *`.
  - `VTodo` wraps an ical4j calendar and changes only the properties Kombu edits. `TaskMerge` merges three versions per property unit.
  - Every call returns a `NextcloudResult`, and writes return `WriteResult`.
- **`test-caldav-server`** (`FakeCalDavServer`, MockWebServer) answers PROPFIND, REPORT, PUT, DELETE and MKCALENDAR for collections of any component set. It has no time-range filter, no PROPPATCH and no `DAV:owner` yet.
- **Task sync.** `data` keeps task lists and tasks in Room (`KombuDatabase` version 4) with the base, local and server versions per task. `sync` runs `TaskSyncEngine` (pull step, then push step) as a `SyncJob` beside the recipe engine. `SyncRunner` holds the lock, and `SyncScheduler` starts it.
- **App.**
  - Navigation uses typed routes (`Route.kt`). The bar has two areas, and the last area used is stored.
  - `Route.Cooking` already takes `servings`, and `Route.RecipeDetail` does not.
  - The shopping sheet (`RecipeShoppingViewModel.open(lines, factor, servings)`) works for one recipe.
- **Nextcloud.**
  - Calendar description and color are shared columns of the calendar.
  - Other WebDAV properties of a collection, and changes a sharee makes to a shared calendar's properties, are stored per user. The sharee sees them, but the owner and other members do not.

## Goals / Non-Goals

**Goals:**
- Reuse the task sync's three-version model, push outcomes and runner. A second sync engine should look and fail like the first.
- Keep everything Kombu writes readable and correct in Nextcloud Calendar (R1): real time zones, a readable servings line, and the recipe link as URL.
- Store a meal so that another member's Kombu, in another language, reads the same recipe, servings and slot.

**Non-Goals:**
- A general calendar app. Kombu shows only the plan calendar, and does not edit attendees, reminders or recurrence.
- Sync-collection (WebDAV sync tokens). The task sync does not use it either; the `ctag` check plus a time-range ETag listing is enough for a plan of a few hundred events.
- Merging recurring events. They are read-only in Kombu (spec meal-plan, "Events from other apps").

## Decisions

### D1 Event support in `caldav-client`

New public API next to the task API, same style and results:

- **`calendars(credentials): NextcloudResult<List<EventCalendar>>`.**
  - It finds collections whose component set contains VEVENT, with href, name, color, `calendar-description`, `ctag`, writable (from `current-user-privilege-set`) and `owned`.
  - A collection without a component set counts as accepting everything (RFC 4791). The task code, unchanged, still requires VTODO in the set.
  - `owned` compares `DAV:owner` with the account's `current-user-principal`. When the server does not report an owner, `owned` is `false`, so Kombu never sends a description it cannot share (D7).
- **`createCalendar(credentials, name, color)`** uses MKCALENDAR with a VEVENT-only component set.
- **`setCalendarDescription(credentials, calendar, text)`** uses PROPPATCH of `calendar-description` and returns a `DescriptionResult`.
  - For a calendar with `owned == false` it returns `DescriptionResult.NotOwner` without a request. A result of its own, rather than a new `NextcloudError` case, leaves the shared error type and its messages in the app unchanged.
- **`eventEntries(credentials, calendar, from, to)`** uses a calendar-query REPORT with a `time-range` filter on VEVENT, returning `EventEntry(href, etag)`.
- **`fetchEvents(credentials, calendar, hrefs)`** uses calendar-multiget, returning `EventResource(href, etag, ics)`.
- **`putEvent(credentials, href, ics, expected)` and `deleteEvent(credentials, href, etag)`** share the guarded write code with the task calls:
  - a `412` becomes `Conflict`;
  - a missing event becomes `Gone`;
  - a refused write on a readable calendar becomes `ReadOnly`.

  `EventCalendar.eventHref(uid)` names new events `<uid>.ics`.

The task and event finders share one PROPFIND over the calendar homes. Only the component filter and the mapping differ, so a collection for both shows up in both lists, as the spec requires.

*Alternatives:*
- A separate client class was rejected: it would duplicate the authentication, error mapping and guarded writes.
- Sync-collection was rejected (see Non-Goals).

### D2 `VEvent` wrapper and meal properties

`VEvent` wraps a parsed ical4j `Calendar` with exactly one master VEVENT, in the same way as `VTodo`:

- **Reading.**
  - It reads `summary`, `start`, `end` (DTEND, or DTSTART plus DURATION), `allDay` (DATE values), `recurring` (RRULE, RDATE or override components), `description`, `url`, `uid`, `recipe` and `servings`.
  - For recurring events, it lists the occurrences in a given period, with ical4j's recurrence set and the overrides in the same resource.
- **Writing.**
  - It writes `withSummary`, `withTime(start, end, zone)`, `withRecipe(id, link)`, `withServings(n, wording)` and `withoutServings()`.
  - Each changes only its own properties, sets `LAST-MODIFIED` and `DTSTAMP`, and increases `SEQUENCE` when the time changes (RFC 5545).
  - Everything else stays as parsed (spec caldav-events, "Events keep what Kombu does not use").
- **Creating.** `VEvent.create(uid, summary, start, end, zone)` writes `DTSTART;TZID=` and `DTEND;TZID=` in the device zone, with the zone's VTIMEZONE included. ical4j builds the VTIMEZONE from its bundled zone data, so it does not depend on the device's tz database.
- **Recipe.**
  - `X-KOMBU-RECIPE` wins.
  - Otherwise the URL is matched against `<server>/index.php/apps/cookbook/#/recipe/<id>` for the signed-in server only. The server base comes in as a parameter.
  - `withRecipe` writes both properties, and clearing removes both.
- **Servings.**
  - `X-KOMBU-SERVINGS` holds a positive integer.
  - The servings line is one line of DESCRIPTION. It is recognized by a per-language table in `caldav-client` (English and German, singular and plural, for example `1 serving`, `4 servings`, `1 Portion`, `4 Portionen`), the same way the parser modules keep their per-language tables (R5).
  - Writing replaces every recognized line with one line in the wording the app passes in (its plural resource), placed first, and keeps all other lines in order.
  - An unreadable `X-KOMBU-SERVINGS` reads as no servings and stays untouched unless servings are set.
- **Merge.** `EventMerge`, like `TaskMerge`, merges base, local and server versions per unit:
  - title is SUMMARY;
  - time is DTSTART together with DTEND or DURATION;
  - servings are `X-KOMBU-SERVINGS` together with the servings line;
  - recipe is `X-KOMBU-RECIPE` together with URL.

  Lines of DESCRIPTION other than the servings line are not edited by Kombu, so they always take the server's text. Two different changes to one unit are a collision.

*Alternatives:*
- Storing the servings only in the description was rejected: it is language-dependent, and users edit it.
- Storing the recipe only as URL was rejected: it breaks when the server address changes.
- Both are kept as fallbacks for reading.

### D3 Slot times in the calendar description

The slot times live in one line of the plan calendar's description:

- **Format.** A line that starts with `Kombu`, then any words and a colon, then three `HH:MM` times in the order breakfast, lunch, dinner. Kombu writes it with a localized label from resources, for example `Kombu meal times: 08:00, 12:30, 18:30` or `Kombu-Essenszeiten: 08:00, 12:30, 18:30`.
- **Reading.**
  - Any language's label is accepted, because only the `Kombu` prefix and the times are parsed.
  - A missing line, or one whose times are not strictly increasing, gives the defaults 08:00, 12:30 and 18:30.
  - Every slot lasts 30 minutes.
- **Writing.** Kombu replaces the line, or appends it, and keeps the other lines of the description.
- **Owner only.** Only the owner writes (spec meal-plan, "Changing the slot times"). For a sharee, Nextcloud would keep the change for that sharee only, and the household would silently disagree. That is why the client refuses a sharee's write (D1) and the plan shows the owner's times instead.

The parsed times are stored with the plan calendar row (D4) and refreshed on every pull.

*Alternatives:*
- A custom WebDAV property on the collection (the first idea in the maintainer's decision) was rejected: Nextcloud keeps such properties per user, so the household would not share them.
- A special event in the calendar was rejected: it would be visible as a meal in every calendar app.
- Times stored per device were rejected: they are not shared.

### D4 Local data model (Room, version 5)

- **`plan_calendar`** holds at most one row:
  - the calendar: `href`, `name`, `color`, `description`, `writable`, `owned`, `ctag`, `state` (`ACTIVE` or `GONE`);
  - `syncedFrom`, the start of the synced period at the last pull;
  - `breakfast`, `lunch` and `dinner` as minutes of the day.
- **`meal`**, with a foreign key to `plan_calendar`, cascading:
  - the sync columns of `TaskEntity`: `href`, `uid`, `baseIcs`, `baseEtag`, `localIcs`, `serverIcs`, `serverEtag`, `state` (`SYNCED`, `CREATED`, `CHANGED`, `DELETED`), `conflict`, `uploadError`, `localChangeSeq`;
  - columns derived from the current local version for queries: `title`, `startAt` and `endAt` (UTC millis), `allDay`, `recurring`, `recipeId` (the Cookbook id), `servings`;
  - `pendingRecipeLocalId`, for a meal planned for a recipe that has no Cookbook id yet (D6).
- **`meal_sync_status`** holds `lastSuccessAt` and `problem`, like `task_sync_status`.

A week is read with one query on `startAt`/`endAt` overlapping the week, plus the recurring rows, whose occurrences `VEvent` expands for that week in the repository. The day and slot of an event follow from `startAt` in the device zone and the stored slot times (spec meal-plan, "Slot of an event").

The tables live in the existing database, which is already excluded from backups and stored outside the cache (spec meal-sync, "Local meal data stays on the device").

*Alternative:* one generic calendar-object table for tasks and meals was rejected. The derived columns differ, and the stable task tables would need a migration of their own for no user benefit.

### D5 Local edits

`MealRepository` follows `TaskRepository`:

- **Adding** creates a `CREATED` row with `VEvent.create` at the slot's time on the chosen day, in the device zone, with recipe and servings.
- **Changing or moving** rewrites `localIcs` from the current local version with the changed units only, in one transaction, so several properties change in one step. A move sets the start to the new slot time and keeps the event's stored length (spec meal-sync, "Unused event content is kept"). Kombu's own meals are 30 minutes long, so they stay 30 minutes. An all-day event has no slot length to keep, so a move turns it into a 30-minute meal at the slot time.
- **Recipe lookup.** The meal's recipe is found through `MealViewDao`: by the pending local recipe id while the recipe has no Cookbook id yet, otherwise by its Cookbook id, and only when the recipe is on the device and not deleted.
- **Removing** marks a synced row `DELETED`, and drops a `CREATED` row. Undo is held in the UI for the snackbar's time and stored only afterwards, as in the shopping list.
- **Refused edits.** An edit is refused, as a typed result the UI turns into a notice, when:
  - the row is in conflict;
  - the calendar is read-only or gone;
  - the row no longer exists;
  - the event is recurring.

  This works like `TaskRepository`'s refused edits (spec meal-plan, "Refused meal edits are pointed out").

Each stored edit asks `SyncScheduler` for a sync shortly after, as task edits do.

### D6 Sync run

`MealSyncEngine` is a third `SyncJob`. `SyncRunner` runs recipes, then tasks, then meals under its one lock. Running after recipes means that a meal planned for a just-created recipe usually finds the recipe's Cookbook id in the same run.

**Pull:**

1. `calendars()`. If the chosen href is missing, mark the calendar `GONE`, delete its rows without pending change or conflict, and stop. Otherwise update its name, color, description, writable, owned and slot times.
2. Compute the synced period, from the Monday of the current week minus 8 weeks to plus 26 weeks, using ISO weeks so that it does not depend on the locale.
3. If the `ctag` is unchanged and the period's start equals `syncedFrom`, stop.
4. Call `eventEntries(from, to)` and compare with the local rows by href and ETag.
5. Fetch new and changed events with `fetchEvents`:
   - a row without pending change takes the server version;
   - a row with a pending change is left to the push: its write, guarded by the old ETag, fails, and the push fetches the server version and merges (D7);
   - a conflict row keeps its local version and gets the new server version.
6. Handle local rows that the listing no longer contains:
   - without a pending change: delete them, because they are gone or have left the period;
   - with a pending change or a conflict: fetch them by href first. An event that another member moved out of the period still exists and is merged by the push, and a conflict row gets its new server version. Only a missing event counts as deleted: a change becomes a deletion conflict, a removal is done, and a conflict loses its server version.
7. Store the `ctag` and `syncedFrom`.

**Push:** every row in `CREATED`, `CHANGED` or `DELETED` without conflict, with the outcomes of the task push:

- `Written` stores the new base and ETag. `Written(null)`, when the server sent no ETag, refetches the event.
- `Conflict` refetches and merges.
- `Gone` on a change becomes a deletion conflict, and on a delete counts as done.
- `ReadOnly` sets `uploadError` and marks the calendar not writable.
- A lost answer is adopted when the server's version equals what Kombu sent.

A row with `pendingRecipeLocalId` first looks up the recipe's Cookbook id through `RecipeIds`. With an id, the recipe link is written into the local version before the upload. Without an id it stays pending and is skipped in this run, and the status counts it as pending. If the recipe was removed before it was ever uploaded, the meal is uploaded with its title only, as a meal without recipe, so that it does not wait forever.

If `localChangeSeq` changed during the run, the engine pushes once more, as the task engine does.

**Runner results.** The result table of the task sync design grows by one column:

- any retryable failure gives `retry()`;
- success or "no plan calendar" from all three gives `success()`;
- otherwise the result is `failure()`.

A Cookbook problem stops only the recipe engine. `401` sets the account-wide `credentialsRejected`, and every engine checks it first.

### D7 Merging and conflicts

`EventMerge` (D2) decides per unit:

- one side changed: take that side;
- the same change on both sides: take it;
- different changes: collision.

A merge without collision is uploaded with `If-Match` on the server ETag it merged with. A collision sets `conflict` and keeps `localIcs` and `serverIcs`.

Resolving a conflict:

- "Keep mine" makes `localIcs` a pending change on top of `serverIcs`/`serverEtag`.
- "Take the server's" copies the server version into base and local.
- A removal conflict offers the same two choices: keep the removal, or bring back the server's event.

The conflict screen shows the four units side by side (spec meal-plan, "Conflicts on meals").

### D8 Plan calendar choice

- **Choosing.** `PlanCalendarRepository` lists `calendars()` for the choice screen and stores the chosen calendar as the single `plan_calendar` row. Choosing another calendar, or stopping, counts the pending changes and conflicts first. The app asks for confirmation when there are any, then deletes the row, and the cascade removes the meals.
- **Creating.**
  - Creating calls `createCalendar` with the name the user enters. The default name and the color come from resources.
  - Kombu then writes the default slot-time line with `setCalendarDescription`, so that a new household calendar states its times from the start. If that write fails, the calendar is still used with the default times.
- **Offline.** Creating, choosing a new calendar and changing slot times need the network. They report the offline problem and change nothing. Everything else works offline.

### D9 App

- **Navigation.**
  - `Route.Plan` (the week view), `Route.PlanCalendars` (choice screen), `Route.MealConflict(localId)` and `Route.SlotTimes` are new routes.
  - The bar gets "Plan" between "Recipes" and "Shopping", and the stored last area accepts the new value.
- **Week view.**
  - It shows a column of seven day cards. Each card shows the all-day events, then three slot rows with their meal chips (title, servings, markers for recurring, conflict and not uploaded).
  - The week starts on the locale's first day of the week, taken from ICU (`android.icu.util.Calendar`), which infers the region of a locale without one; `WeekFields.of(locale)` falls back to Sunday for German without a region. Arrows and a horizontal swipe change the week, within the synced period, and a "Today" action goes back to the current week.
  - The title bar has the status light of the meal sync, pull to sync, and a menu with "Choose plan calendar", "Meal times" and "Add to shopping list".
  - Dates and times are formatted with the locale (R5).
- **Meal sheet.** One bottom sheet serves adding and editing:
  - a search field over the local recipes, with free text when nothing is picked;
  - a servings stepper;
  - day and slot pickers for moving;
  - "Open recipe" and "Remove" for an existing meal.
- **Recipe view.**
  - `Route.RecipeDetail` gets `servings: Int? = null`. When the recipe states servings, the view starts with the given number instead of the stored one. Cooking mode and the shopping sheet already take the view's servings.
  - A "Plan" action opens a dialog with a date picker limited to the synced period, a slot choice (dinner preset), and the view's servings. Afterwards a snackbar offers "Show", which opens the plan on that week.
- **Shopping from the plan.**
  - `RecipeShoppingViewModel.open` takes a list of parts `(lines, factor, mealTitle)`, and the single-recipe call becomes one part. Each part's lines are scaled by its own factor before the existing row building merges equal names over all parts.
  - The factor is the meal's servings divided by the recipe's, or 1 when either is missing.
  - The sheet header names the included meals and those left out.
  - A date-range dialog picks the period, from today to the end of the shown week by default.
- **Logout.** `AccountLocalData.unsyncedCount()` adds the meal rows in `CREATED`, `CHANGED`, `DELETED` or with a conflict. `clearAll()` also deletes the `plan_calendar` row and resets `meal_sync_status`.
- **Strings.** All new texts are in `values/` and `values-de/`:
  - the servings plural used in the event description;
  - the slot-time label;
  - slot names, messages, notices and accessibility labels.

### D10 Dependencies

Nothing new at runtime or for tests. `caldav-client` keeps dav4jvm (MPL-2.0), Ktor (Apache-2.0) and ical4j (BSD-3-Clause). `test-caldav-server` gains time-range filtering, PROPPATCH and `DAV:owner` in its own code.

## Offline behaviour and failure modes

- **Offline.** Reading the plan, adding, changing, moving and removing meals, opening recipes, planning from the recipe view and shopping from the plan all work without network. They are stored at once and uploaded on the next sync.
- **Online only.** Loading the calendar choice, creating a calendar and changing slot times need the network. Without it they report that the server cannot be reached and change nothing.
- **Network lost during a sync.** Every event write is one PUT or DELETE, and the local row changes only after its answer in one transaction. A lost answer is detected on the next run by comparing the server's content (D6).
- **Server errors and timeouts.** The meal problem is recorded, the runner retries with backoff, and the recipe and task engines run anyway.
- **`401`.** All engines stop, and the local data, including pending meals, is kept until the user signs in again.
- **Calendar read-only or gone.** The pending change is kept and marked, and the plan shows a notice (spec meal-sync, "Refused writes to the plan").
- **Recipe deleted in the Cookbook.** The meal keeps its title and recipe id, and opening it says that the recipe is not available.
- **Recipe not yet uploaded.** The meal waits as a pending change until the recipe has a Cookbook id (D6).
- **Time zone change.** Meals keep their stored zone and instant. The week view places them by the device's current zone, so a meal planned at 18:30 in one zone shows at its local time after travelling. This is shown, not rewritten.

## Test strategy

- **`caldav-client` (JVM, 90 % lines / 80 % branches).**
  - `VEvent` with fixture events from Nextcloud Calendar, Thunderbird-style and Kombu-written files, all invented content:
    - reading of start and end with TZID, UTC, floating and DATE values, and DURATION;
    - recipe from the property, from the URL, a foreign URL, and an unreadable servings value;
    - the servings line in English and German, replacing a line in the other language, and keeping other lines;
    - unknown properties, reminders and attendees surviving a write;
    - `SEQUENCE` on time changes;
    - recurrence expansion with an override.
  - `EventMerge` covers one side, both sides the same, and a collision for each unit, plus description text changed on the server.
  - `CalDavClient` event calls run against `FakeCalDavServer`:
    - discovery with an event calendar, a mixed collection and a task-only one;
    - owner and sharee;
    - create;
    - PROPPATCH, and its refusal for a sharee without a request;
    - time-range listing, multiget, and the guarded writes with each outcome;
    - `401`, `5xx` and a dropped connection.
- **`sync` (JVM, 80 % / 70 %).** `MealSyncEngine` runs against `FakeCalDavServer` and an in-memory store, with one test per spec scenario of meal-sync and per outcome of D6:
  - the `ctag` and period skip, and a period move after midnight on a Monday;
  - a pending row whose event moved out of the period;
  - a gone calendar;
  - read-only;
  - the lost answer;
  - a recipe without Cookbook id;
  - the re-push after a change during the run.

  `SyncRunner` tests cover three engines and the extended result table.
- **`data` (Robolectric, 80 % / 70 %).**
  - `RoomMealStore` and `MealRepository`: edits, refused edits, the week query with recurring rows, slots from start times, conflict resolution, choice changes with confirmation counts, and the status flow.
  - The slot-time line parser and writer.
  - Migration 4 → 5 with `MigrationTestHelper`, checking that recipe and task rows survive.
- **`app` (Robolectric Compose tests, existing thresholds).**
  - The bar with three areas and the last area remembered.
  - The week view: first open, week navigation, locale week start.
  - Adding a recipe meal and a free-text meal, moving, changing servings, removing with undo.
  - Read-only and gone notices, and the conflict screen.
  - The status light.
  - The Plan action in the recipe view.
  - Opening a recipe at the meal's servings and starting cooking mode with them.
  - Shopping from the plan with two recipes.
  - Logout counts.
  - Every screen in English and German.
- **Device (manual, not in CI).**
  - An instrumented smoke test in `sync` runs `MealSyncEngine` on ART against `FakeCalDavServer`. It covers ical4j time zones, VTIMEZONE generation and recurrence expansion on Android.
  - The emulator or the maintainer's phone covers the main flows after apply.
- **Real server (manual).** A temporary JVM check runs against a throwaway Nextcloud in Docker with two accounts and a shared calendar. It verifies:
  - that `calendar-description` set by the owner is seen by the sharee;
  - that `DAV:owner` tells owner from sharee;
  - that the time-range REPORT includes recurring events;
  - that Kombu's events show at the right time in Nextcloud Calendar;
  - the merge scenarios with the second account writing.

  The container is removed afterwards, and nothing of it is committed.

## Risks / Trade-offs

- [ical4j's time zone or recurrence code needs a class Android lacks, as the 4.1.1 zone provider once did] → The instrumented smoke test runs it on ART before any screen relies on it. A failure is a blocker to report, with options.
- [`DAV:owner` is missing or differs on other servers] → `owned` is then `false`: the times are read but not changed, which is safe. The real-server check confirms Nextcloud's behaviour.
- [Someone edits the slot-time line by hand into something unreadable] → The defaults apply, and the owner's next change in Kombu writes a clean line.
- [A user chooses a busy personal calendar as the plan] → Every event shows as a meal in the nearest slot. The synced period limits the amount. The choice screen's hint suggests a separate calendar.
- [The servings line and `X-KOMBU-SERVINGS` disagree after a hand edit in Nextcloud Calendar] → The property wins, and the next change in Kombu rewrites the line. This is documented in the README.
- [A third sync engine makes runs longer] → The `ctag` skip makes an unchanged plan cost one PROPFIND.

## Migration Plan

- `MIGRATION_4_5` adds `plan_calendar`, `meal` and `meal_sync_status`. Recipes, task lists, tasks and pending changes stay unchanged, and the migration test covers this.
- The stored last area accepts the new value, and old values still parse.
- There is no downgrade: as before, no destructive fallback is configured.
