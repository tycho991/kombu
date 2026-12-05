# Tasks

## 1. Events in `caldav-client`

- [x] 1.1 Extend `FakeCalDavServer` with a time-range filter for VEVENT in calendar-query, including recurring events with an occurrence in the range. Also add PROPPATCH of `calendar-description`, and `DAV:owner` with a configurable owner per collection (design D10). Verify with tests of the server's own answers in `test-caldav-server`.
- [x] 1.2 Implement `VEvent` (design D2). Verify with JUnit 5 and invented fixture events:
  - reading start and end with TZID, UTC, floating and DATE values, and with DURATION; reading all-day and recurring events;
  - writing summary and time, with `SEQUENCE` raised on a time change;
  - creating an event in `Europe/Berlin` with its VTIMEZONE;
  - unknown properties, a reminder and an attendee surviving a write;
  - occurrences of a weekly event with an override in a given period.

  Cover the spec scenarios "Unknown properties survive" and "Dinner in Nextcloud Calendar", the latter by its content. Write KDoc for the public API.
- [x] 1.3 Implement the meal properties in `VEvent` (design D2): the recipe from `X-KOMBU-RECIPE` or the Cookbook URL of a given server, and servings from `X-KOMBU-SERVINGS` or the English and German servings line, through a per-language table. Verify the spec scenarios "Recipe in its own property", "Only the link", "Link to another site", "Setting servings", "Changing servings written in another language", "Only the line" and "Unreadable property". Write KDoc.
- [x] 1.4 Implement `EventMerge` for the units title, time, servings and recipe (design D2, D7). Verify with JUnit 5: a change on one side, the same change on both sides, and a collision for each unit, plus description text changed on the server while servings changed locally.
- [x] 1.5 Implement `calendars`, `createCalendar`, `setCalendarDescription` with `NotOwner`, `eventEntries`, `fetchEvents`, `putEvent`, `deleteEvent` and `EventCalendar.eventHref` (design D1). Share the PROPFIND and the guarded writes with the task calls. Verify against `FakeCalDavServer`:
  - the spec scenarios "Own and shared calendars", "Calendar for events and tasks", "No calendar", "New calendar", "Owner changes the description", "Shared calendar" and "Events of three weeks";
  - "Changed meanwhile", "Address taken", "Deleted meanwhile", "Read-only calendar" and "Rejected credentials";
  - `5xx` and a dropped connection.

  The existing task tests stay green. Write KDoc, and keep 90 % lines and 80 % branches.

## 2. Local plan data (`data`)

- [x] 2.1 Add the entities, DAOs and `MIGRATION_4_5` for `plan_calendar`, `meal` and `meal_sync_status` (design D4), and export `5.json`. Verify the migration with `MigrationTestHelper`, checking that recipes, task lists, tasks and their pending changes survive.
- [x] 2.2 Implement the slot-time line parser and writer (design D3). Verify with tests:
  - the defaults for a missing or unordered line;
  - English and German labels;
  - replacing and appending the line while other lines stay unchanged;
  - the spec scenario "Default times".
- [x] 2.3 Implement `LocalMealStore` and `RoomMealStore`, with compare-and-set writes and inserts that check the plan calendar in the same transaction. Add the week query with recurring rows expanded and the slot of each event (design D4). Verify with Robolectric tests, covering the spec scenarios "Event from another app", "All-day event", "Several meals in a slot" and "Recurring event".
- [x] 2.4 Implement `MealRepository` (design D5). It covers adding, changing, moving and removing meals in one step each, the 30-minute end for Kombu's meals and the kept duration for others, and refused edits as typed results. Verify the spec scenarios:
  - "Planning a recipe", "Free text", "Recipe without servings", "Moving to Thursday" and "Changing servings";
  - "Added and removed offline", "Move and servings in one edit" and "Meal gone while its details are open";
  - refusals for conflict, read-only, gone and recurring meals.
- [x] 2.5 Implement `PlanCalendarRepository` (design D8): the calendar list, choosing, creating with the default slot-time line (online only), changing slot times (owner only, online only), and changing or stopping the plan calendar with confirmation counts. Add conflict resolution, the meal sync status flow and `clearAll`. Verify the spec scenarios:
  - "Choosing a shared calendar", "Creating a calendar", "Choosing offline" and "Pending changes";
  - "Later dinner", "Shared calendar" and "Offline" of "Changing the slot times";
  - "Keep mine" of meal-sync, and taking the server's version for a change conflict and for a removal conflict;
  - "Status after an offline sync attempt".

  Keep 80 % lines and 70 % branches.

## 3. Meal sync (`sync`)

- [x] 3.1 Implement the pull of `MealSyncEngine` (design D6): calendar update and slot times, the synced period, the `ctag` and period skip, downloads, merges into pending rows, the fetch for pending rows missing from the listing, and a gone calendar. Verify against `FakeCalDavServer` with an in-memory store:
  - the spec scenarios "Old meals", "Far ahead", "Reading offline", "Another member plans a meal", "Unchanged calendar", "Removed elsewhere, changed here" and "Times set by another member";
  - a period move on a Monday;
  - a pending meal whose event another member moved out of the period;
  - "Calendar no longer shared" at the data level.
- [x] 3.2 Implement the push (design D6, D7): guarded creates, changes and deletes; the merge with one guarded retry; `Written(null)`, the lost answer, `ReadOnly` and `Gone`; meals waiting for a recipe's Cookbook id; and the re-push after a change during the run. Verify the spec scenarios "Upload after going online", "Servings here, moved there", "Different servings", "Sharing changed to read-only", "Reminder survives a move" and "Network lost during a sync".
- [x] 3.3 Add `MealSyncEngine` as the third job of `SyncRunner`, and extend the result table (design D6). Verify with `SyncRunner` tests:
  - three engines under one lock;
  - "Cookbook missing" of meal-sync;
  - `401` stopping all engines;
  - retry on a meal-only network failure;
  - success without a plan calendar.

  Keep 80 % lines and 70 % branches.
- [x] 3.4 Add an instrumented smoke test in `sync` that runs `MealSyncEngine` with an in-memory Room database against `FakeCalDavServer` on ART. It covers time zones, VTIMEZONE creation and recurrence expansion. Run it on an emulator or the maintainer's phone (manual, not in CI) and record the result here.

  Result (2026-12-04): `MealSyncOnDeviceTest` passed on an Android 16 (API 36) emulator in 6 s. It covered the weekly event expanded into Friday's dinner slot in Berlin time, a new meal written with VTIMEZONE and `TZID=Europe/Berlin`, a moved meal that kept its reminder, and an unknown property that survived.

## 4. Plan area (`app`)

- [x] 4.1 Add the area "Plan" to the navigation bar between "Recipes" and "Shopping", remember it as the last area, and add `Route.Plan`. Verify with Compose tests for "Back to the shopping list", "Back to the plan" and "Cooking without the bar". Add en and de strings.
- [x] 4.2 Build the plan calendar choice screen (`Route.PlanCalendars`), with the first-open explanation, choosing, creating and stopping with confirmation (design D8, D9). Verify with Compose tests for "First open", "Choosing a shared calendar", "Creating a calendar", "Choosing offline" and "Pending changes". Add en and de strings.
- [x] 4.3 Build the week view (design D9): days from the locale's first day of the week, today marked, all-day events, slots, meal chips with their markers, week navigation within the synced period, the status light, pull to sync and the menu. Verify with Compose tests:
  - "Opening the plan", "Next week", "Several meals in a slot", "Event from another app", "All-day event" and "Recurring event";
  - "Planned offline", in English and German.

  Add en and de strings and accessibility labels.
- [x] 4.4 Build the meal sheet for adding and editing: recipe search, free text, servings, day and slot pickers, and removing with undo (design D9). Verify with Compose tests for "Planning a recipe", "Free text", "Recipe without servings", "Moving to Thursday", "Changing servings", "Undo" and "Meal gone while its details are open". Add en and de strings, including the servings plural written to events.
- [x] 4.5 Show read-only and gone notices, refused-edit notices and the meal conflict screen (`Route.MealConflict`). Verify with Compose tests for "Shared read-only", "Calendar no longer shared", "Moved on both sides" and taking the server's version. Add en and de strings.
- [x] 4.6 Build the meal-times screen (`Route.SlotTimes`): editable for the owner, ordered times, read-only for a sharee, offline error. Verify with Compose tests for "Later dinner", "Shared calendar" and "Offline". Add en and de strings, including the slot-time label written to the description.

## 5. Recipes and shopping (`app`)

- [x] 5.1 Add `servings` to `Route.RecipeDetail`, and an "Open recipe" action for recipe meals. Verify with Compose tests for "Cooking for six" (the recipe view and cooking mode at 6 servings) and "Recipe deleted". Add en and de strings.
- [x] 5.2 Add the "Plan" action to the recipe view, with the day and slot dialog and the message with "Show" (design D9). Verify with Compose tests for "Plan for Sunday" and "No plan calendar". Add en and de strings.
- [x] 5.3 Generalize `RecipeShoppingViewModel.open` to parts with their own factors and meal titles. Add "Add to shopping list" to the plan with its period dialog (design D9). Verify with tests:
  - "Shopping for the rest of the week", "No planned recipe", "Two meals with flour" and "Free text left out";
  - the existing recipe-shopping tests, unchanged.

  Add en and de strings.
- [x] 5.4 Extend logout: count pending meal changes and clear the meal data and the plan calendar choice (design D9). Verify "Pending meal changes", "Logout online" and "Logout offline" in the existing logout tests.

## 6. Documentation and checks

- [x] 6.1 Update the README: the meal plan in the feature list, the shared plan calendar, the slot-time line in its description, and that `X-KOMBU-SERVINGS` wins over a hand-edited servings line. Verify that the README renders and names no server or account.
- [x] 6.2 Run the full quality gates (`./gradlew check` with coverage, detekt, ktlint, Android Lint, warnings as errors), with no new baseline or suppression. Verify that the command passes locally and that CI is green on `dev`.
- [x] 6.3 Run the manual real-server check against a throwaway Nextcloud in Docker with two accounts and a shared calendar (design, test strategy). Check:
  - the description set by the owner is seen by the sharee;
  - `DAV:owner` tells owner from sharee;
  - recurring events are in the time-range listing;
  - Kombu's events show at the right time in Nextcloud Calendar;
  - the merge scenarios hold with the second account writing.

  Record the results here and remove the container. Commit nothing from it.
  - Result (Nextcloud 31 with Calendar 5.5 in Docker, reached on localhost only; two throwaway accounts, the owner sharing the plan calendar read-write with the second): the owner created the calendar with Kombu's CalDAV client and set a description with a free first line and the line `Kombu meal times: 08:00, 12:30, 19:00`. The sharee saw the same description. `DAV:owner` gave owned and writable for the owner, and not owned but writable for the sharee.
  - Kombu's sync engine planned three meals for the owner, and all rows came back synced. A time-range query of two minutes around 18:30 Berlin found the first one. It was stored with `DTSTART;TZID=Europe/Berlin`, a `VTIMEZONE`, `X-KOMBU-SERVINGS:4` and the line `4 Portionen` in `DESCRIPTION`. The sharee wrote a weekly event (`RRULE:FREQ=WEEKLY`) starting two weeks earlier. The listing of the next week included it, and the sync pulled it as synced.
  - Merge: the owner changed the servings in Kombu while the sharee moved the event to the next day. After the sync the server had the new day and the new servings, and the row was synced. When both moved the same meal to different days, the row became a conflict "changed on both sides". When the sharee deleted a meal the owner had renamed, the row became a conflict "deleted on the server".
  - Nextcloud Calendar in Chrome, opened as the sharee in the Berlin time zone, showed the merged meal on the new day at 18:30–19:00, the weekly event on its weekday at 19:00–20:00, and the sharee's version of the conflicting meal at 18:30–19:00.
  - The container, its volume, the image, the password files, the browser script and the temporary test were removed afterwards.
- [x] 6.4 Check the main flows on a device with a real account, after asking the maintainer: choose or create the plan calendar, plan from the recipe view, move a meal, change servings offline and sync, shop for the week, and see the events in Nextcloud Calendar. Record the results here.
  - Result (2026-12-05, debug build on a Pixel 8 with Android 16 in German, three-button navigation, the maintainer's account, a new test calendar): the chooser listed the account's calendars and marked the read-only one. A new plan calendar was created by name. The week ran from Monday. Planning from the recipe view at 4 servings put the recipe on today's dinner, synced. A free-text meal was added through a slot. Moving a meal through its sheet worked. With Kombu's network blocked (`cmd connectivity set-package-networking-enabled false`), raising the servings to 6 was stored at once. The sync then showed "Offline · 1 Änderung wartet" and the server error, and uploaded the change once the network was back. Shopping for the rest of the week listed the recipe's ingredients at 6 servings and named the free-text meal as left out; with no shopping list chosen on this fresh login, the sheet said so, and nothing was added to the maintainer's lists. After a reinstall, the app opened on the plan, the area used last.
  - Found and fixed on the device: the slot chips of the plan dialog covered its title, since `DatePickerDialog` stacks its content in a box of fixed height (now a dialog of its own with calendar, slots and buttons in one scrolling column). The meal sheet opened half expanded with its buttons behind the navigation bar (now fully expanded). The week opened at its first day with today out of sight, and "Show" did not reach the planned day (the week now scrolls to today or to the asked-for day). Each fix has a test.
  - The events in Nextcloud Calendar were checked in 6.3. The maintainer was asked to look at the test calendar and to delete it, and continued without reporting a problem.

## Workflow follow-up

- Run a code review at level high over everything since the previous dev tag before the next dev release.
- Archive the change after the checks in 6.3 and 6.4 are recorded.
