# Proposal

## Why

Kombu is meant to replace the household's proprietary chore app, and the chores phase was blocked on the open points O16–O18 of the planning document. The maintainer decided them on 2026-12-06. Every other area (recipes, plan, shopping) is in daily use, and the task sync that the shopping list runs on already carries everything a chore list needs.

## What Changes

- **A new area "Household"** in the navigation bar, next to Recipes, Plan and Shopping. It shows the rooms of the household with a progress bar each, and in each room its chores with an urgency bar (R3: urgency is the time since the chore was last done relative to its interval, not a deadline).
- **Chores are tasks in a shared CalDAV task list** that the user chooses or creates for chores (fixed decision: chores live in shared CalDAV task lists). A chore is one VTODO:
  - its room is in `CATEGORIES`;
  - its interval is in `X-KOMBU-INTERVAL`;
  - its effort (light, medium, heavy) is in `X-KOMBU-EFFORT`.
  - Kombu writes no repeat rule. When a chore is done, Kombu sets `DUE` to the day it was done plus the interval, so that Nextcloud Tasks and Tasks.org show a sensible due date (R1).
- **Every completion is its own completed VTODO** in the same list. It points to its chore with `RELATED-TO`, and it names the person who did it (their Nextcloud account) and when. Two people ticking off the same chore therefore never overwrite each other (R2). These entries are the history for "who did it" (D15), and for the points that a later change may add.
- **Ticking off in another app counts.** Some household members may use Nextcloud Tasks or Tasks.org. When a chore arrives completed from such an app, Kombu records a completion without a known person and opens the chore again with its next due date.
- **Adding and editing chores:** name, room, interval (days, weeks or months), effort, and when the chore is next due; deleting chores; renaming a room for all its chores.
- **Kombu's own starter catalog of rooms and chores** in English and German, with intervals and efforts (O17). Its wording is Kombu's own (R6), because the old app has no export. When the chore list is empty, the user picks rooms from the catalog.
- **A fairness view** (O18, first step): who did what share of the chores in the last four weeks, weighted by effort. Points, challenges and rewards are left to a later change, but the data they need (who, when, effort) is recorded from the start.
- **A chosen task list gets a use**, either shopping or chores. The shopping list shows only shopping lists, and the household area only the chore list.
- **The household area has the same bottom input field** as the other areas, with the hint "Add a chore" and suggestions from the starter catalog.
- **Old completion entries are pruned** after one year, so that the list does not grow without bound.

### Out of scope

- reminders or notifications for overdue chores (a later, small change);
- points, challenges, rewards and rankings (O18, later);
- a vacation pause, chores assigned to a person, room photos, and a room order set by hand;
- importing data from the old chore app, which has no export;
- several chore lists at a time: Kombu uses one chore list, as it uses one plan calendar.

## Capabilities

### New Capabilities

- `household-chores`: the household area, covering:
  - choosing the chore list;
  - rooms with progress, chores with urgency;
  - ticking off with the person and undo;
  - adding, editing and deleting chores;
  - how chores and completions are stored in CalDAV, and completions from other apps;
  - pruning of completion entries;
  - the fairness view;
  - conflicts, read-only and gone lists, and the sync status in the area.
- `chore-catalog`: Kombu's starter catalog of rooms and chores per language, with interval and effort per chore, and how the app language chooses it.

### Modified Capabilities

- `caldav-tasks`: tasks also carry a due date, a relation to another task, the chore properties (interval, effort) and the completion properties (marker, person). These are read and written without losing anything else.
- `task-sync`:
  - a chosen list has a use, shopping or chores;
  - when both sides changed the due date of a chore, the two versions merge to the later date instead of becoming a conflict.
- `shopping-list`:
  - the navigation bar gets the fourth area "Household";
  - managing and switching lists covers only the lists used for shopping.
- `input-bar`: the household area has the same bottom input field as the other areas.

## Impact

- **New pure Kotlin module `chores`** (no Android dependency, unit-tested):
  - the starter catalog files per language;
  - intervals, due dates, urgency, room progress, fairness shares;
  - the mapping between chores and completions.
- **`caldav-client`:**
  - `VTodo` gains accessors for `DUE`, `RELATED-TO` and the `X-KOMBU-*` chore properties;
  - `TaskMerge` gets the merge rule for chore due dates.
- **`data`:** a Room migration adds the use of a task list and extracted chore columns to the task tables, and adds a chore repository on top of the task repository.
- **`sync`:** a step after each task download turns chores completed in other apps into completion entries, and prunes old ones.
- **`app`:**
  - the new area: room view, chore sheet, catalog picker, fairness view, list choice;
  - `Area.HOUSEHOLD` and its navigation;
  - strings in `values/` and `values-de/` (R5).
- **No new dependency.** It uses ical4j and dav4jvm (already used) and a Material symbol for the area icon, as with the other areas. It needs no Google Play Services.
- **Rules it relies on:**
  - fixed decisions: no own backend, chores in shared CalDAV task lists, one Nextcloud account per household member, no Google Play Services;
  - design rules R1, R2, R3, R4 (fixtures with invented rooms and names), R5 and R6.
- **Quality gates** stay unchanged: coverage thresholds, detekt, ktlint, Android Lint and warnings as errors.
