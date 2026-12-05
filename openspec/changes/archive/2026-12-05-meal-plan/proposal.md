# Proposal

## Why

The household plans its meals on paper or in chats, apart from the recipes and the shopping list it already keeps in Kombu. With recipes, cooking mode and the shopping list in place, the next step on the roadmap is a meal plan: it decides which recipe is cooked when, for how many people, and what has to be bought for it. The maintainer chose it as the next phase (planning question O6) and decided how a meal points to its recipe (O8).

## What Changes

- New area "Plan" in the navigation bar, between "Recipes" and "Shopping".
- The household keeps its plan in a shared CalDAV calendar in Nextcloud. Kombu lets the user choose one of the account's calendars as the plan, including one shared by another account, or create a new one.
- A week view shows each day with three meal slots: breakfast, lunch and dinner. The user can switch between weeks, add a meal to a slot, move it to another day or slot, change its servings, and remove it, with undo.
- A meal is a recipe or a free text such as "Leftovers". A recipe meal stores the recipe's name as the event title, the recipe's link in the Cookbook web interface as the event's URL, and the recipe id in an `X-KOMBU-RECIPE` property as a backup. Opening a recipe meal shows the recipe at the meal's servings, so that cooking mode and the shopping list use them.
- A meal can carry its own servings. They are stored as a readable line in the event's description and in an `X-KOMBU-SERVINGS` property.
- The slot times default to 08:00, 12:30 and 18:30, each lasting 30 minutes. They are shared in the household as a line in the plan calendar's description, and the calendar's owner can change them in Kombu. Events from other apps are shown in the slot nearest to their start time, and all-day events above the slots.
- The recipe view gets a "Plan" action, which adds the recipe to a day and slot with the servings the view shows.
- From the plan, the ingredients of the recipe meals of a chosen period can be put on a shopping list, each recipe scaled to its meal's servings, through the existing sheet of recipe-shopping.
- The plan works without network. A sync, like the one for task lists, downloads server changes and uploads local changes without overwriting. It merges concurrent changes per property, and turns colliding changes into conflicts that the user decides. The plan shows a status light.
- `caldav-client` learns events (VEVENT): finding the account's calendars, creating one, listing, reading, writing and deleting events with ETag guards, and keeping whatever Kombu does not use.

Out of scope:
- creating or editing recurring meals: recurring events from other apps are shown, read-only;
- reminders and notifications;
- nutrition values, costs and leftovers tracking;
- several plan calendars at the same time;
- slots other than breakfast, lunch and dinner;
- household chores (a later phase);
- importing plans from other apps.

Fixed decisions and design rules this change relies on:
- CalDAV for the plan (decision D3 of the project), and Nextcloud's own sharing for the household;
- offline-first with conflict detection, as for recipes and task lists;
- R1: what Kombu writes stays readable in Nextcloud Calendar and other clients;
- R2: no change is lost silently;
- R4: nothing personal in the repository; fixtures use invented names;
- R5: all texts, including the servings line in the description, come from string resources in English and German.

No new dependency: dav4jvm, Ktor with OkHttp and ical4j are already used by `caldav-client`.

## Capabilities

### New Capabilities

- `caldav-events`: reading and writing calendar events (VEVENT) on the CalDAV server: finding calendars, creating one, reading and changing its description, and listing events by time range. Also reading, writing and deleting events guarded by ETags, keeping unknown content, and the meal properties `URL`, `X-KOMBU-RECIPE` and `X-KOMBU-SERVINGS`.
- `meal-plan`: the meal plan in the app. It covers:
  - choosing or creating the plan calendar, the week view with slots, and the shared slot times;
  - adding, moving, changing and removing meals, recipe meals and free-text meals;
  - opening a meal's recipe at its servings, and the "Plan" action of the recipe view;
  - read-only and gone calendars.
- `meal-sync`: the local copy of the plan calendar and its sync. It covers download, offline edits, upload without overwriting, per-property merge, conflicts and their resolution, triggers, failures and status.

### Modified Capabilities

- `shopping-list`: the requirement "Areas of the app" gets the third area "Plan".
- `recipe-shopping`: a new requirement adds the ingredients of planned meals of a period to a shopping list, with the existing sheet, each recipe scaled to its meal's servings.
- `nextcloud-account`: logout also counts pending meal changes and deletes the local meals and the plan calendar choice.

## Impact

- `caldav-client` (pure Kotlin): new event model, a `VEvent` wrapper over ical4j, calendar discovery and creation, a time-range listing, and property merging for events, with MockWebServer and fixture tests.
- `data` (Room): new tables for the plan calendar, its meals and the meal sync status, with a database migration. Also a meal repository and the plan preferences (the slot times read from the calendar).
- `sync`: a `MealSyncEngine` with pull and push steps beside the task sync, run by the existing scheduler and runner.
- `app`:
  - the "Plan" area: week view, meal sheet, plan calendar management and conflict screen;
  - the "Plan" action in the recipe view;
  - opening a recipe with given servings;
  - the shopping sheet for a period;
  - new string resources in English and German.
- Database version increases; existing data stays unchanged.
- README: the meal plan in the feature list and its sync behaviour.
