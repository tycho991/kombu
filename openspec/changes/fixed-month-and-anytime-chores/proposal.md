# Proposal

## Why

Moving a household from its former chore app showed two kinds of chore that Kombu cannot express yet:
- chores tied to calendar months, such as swapping jackets and shoes for the season in April and October;
- chores without a rhythm that are done "whenever needed", such as cleaning the bin.

Today the first can only be approximated by an interval, which drifts away from the months. The second can only be a one-off task, which leaves its room after the first tick. Both should work as real chores, so the household can stop using the old app without bending its plan.

## What Changes

- **Chores on fixed months.** A chore can be due in chosen calendar months instead of every n days, weeks or months.
  - It falls due on the first day of each chosen month.
  - Ticking it off counts for the chosen month nearest to the day it was done, and makes it due at the start of the next chosen month after that one.
  - Its urgency grows from the start of the previous chosen month to its due date, so it keeps following R3.
- **Anytime chores.** A chore can have no rhythm at all.
  - It has no due date and no urgency, and it does not count towards a room's progress or its number of due chores.
  - It stays in its room after it is ticked off. Ticking it records a completion with the person, which the fairness view counts.
  - The room shows when it was last done.
- **The chore sheet** offers three ways to plan a chore: every n days, weeks or months; in chosen months; or anytime.
- **Stored readably (R1).**
  - A chore on fixed months keeps its all-day `DUE`, so other apps show its next date. It also keeps a fallback `X-KOMBU-INTERVAL`, so older Kombu versions treat it as a chore with a similar interval.
  - An anytime chore is an open task without `DUE`.
- **Completed elsewhere.** A chore of either kind that another app, or an older Kombu, marked completed is reopened as today. A completion entry that already exists for that moment is not recorded a second time.

Out of scope:
- New lines in the starter catalog, and any catalog format for the new kinds (spec chore-catalog is unchanged).
- A fixed day other than the first of the month, fixed weekdays, or "every second April".
- Reminders and notifications for chores.
- Importing data from other chore apps. Moving a household's existing chores stays a manual step.

## Capabilities

### New Capabilities
None.

### Modified Capabilities
- `household-chores`:
  - new requirements "Chores on fixed months" and "Anytime chores";
  - changed requirements: which tasks are chores, urgency, rooms with progress, ticking off, chores done in other apps, and adding and editing a chore.

  This capability is introduced by the change `household-chores`, which is not archived yet. It must be archived before this change, so that these deltas apply to its main spec.
- `caldav-tasks`: the requirement "Chore and completion properties" gains `X-KOMBU-MONTHS` and `X-KOMBU-ANYTIME`. This requirement is also added by `household-chores`, with the same ordering constraint.

## Impact

- **`chores` module (pure Kotlin):**
  - a schedule type covering interval, fixed months and anytime;
  - the month arithmetic: nearest chosen month, next and previous start, and the fallback interval;
  - urgency for fixed months.
- **`caldav-client`:** accessors for `X-KOMBU-MONTHS` and `X-KOMBU-ANYTIME`.
- **`data`:**
  - Room migration 7 → 8 with the local columns `months` and `anytime`;
  - an anytime task counts as kind `CHORE`;
  - `ChoreRepository` ticks, saves and undoes by schedule;
  - the newest completion per anytime chore is read for "last done".
- **`sync`:** `ChoreReconcile` handles completed fixed-month and anytime chores, and skips a completion entry that already exists for the same moment.
- **`app`:**
  - the chore sheet gets the schedule choice, month chips and a hidden due picker for anytime;
  - room rows for both kinds;
  - new strings in English and German.
- **Fixed decisions and rules relied on:**
  - CalDAV task lists (VTODO) via ical4j;
  - offline-first editing;
  - R1, because other apps keep showing a date or an open task;
  - R2, because nothing is lost when old and new versions meet;
  - R3, because urgency stays time since last done;
  - R5, because month names come from the locale and all texts are resources.
- **Dependencies:** none new. Quality gates stay unchanged.
