# Design

## Context

The change `household-chores` (design D3, D5, D6, D10) stores a chore as one open VTODO with the following properties and no `RRULE`:
- `X-KOMBU-INTERVAL`;
- `X-KOMBU-EFFORT`;
- an all-day `DUE`.

`DUE` is the only source of urgency. Other parts are built around this:
- `ChoreInterval` in the module `chores` does the arithmetic.
- `ChoreRepository.tick` writes the completion entry and the new due date in one transaction.
- `ChoreReconcile` reopens chores that other apps completed. It gives each completion entry a deterministic UID, `<chore uid>-done-<UTC time>`.
- The local `tasks` table keeps extracted columns (`kind`, `dueDay`, `choreInterval`, `completedAt`, `relatedUid`, …) at Room version 7.
- A task counts as kind `CHORE` only with a readable interval.

Household members may run different Kombu versions for a while. Kombu keeps unknown properties of a task when it writes one (spec caldav-tasks "Tasks keep what Kombu does not use"), so an older version never drops the new properties. It does not understand them, though.

## Goals / Non-Goals

**Goals:**
- One schedule model in pure Kotlin that the data, sync and app layers share, so the rules about which property wins live in one place.
- Older Kombu versions and other apps keep seeing something sensible: a date or an open task, never a broken one.
- No change to how interval chores behave or are stored.

**Non-Goals:**
- Changing the starter catalog or its file format.
- Server-side migration. Existing chores keep their properties until a user edits them.

## Decisions

### D1 One schedule type with a fixed precedence

`chores` gets a sealed `ChoreSchedule` with three cases:
- `Every(interval: ChoreInterval)`;
- `InMonths(months: FixedMonths)`;
- `Anytime`.

A function `ChoreSchedule.read(interval, months, anytime)` turns the raw property texts into a schedule. It returns `null` for a one-off task and decides in this order:
1. Readable months, while the interval is missing or equal to their fallback interval (D2): `InMonths`.
2. A readable interval: `Every`.
3. The anytime marker: `Anytime`.
4. Otherwise `null`.

Why this order:
- When an older Kombu changes the interval of a chore on fixed months, the interval no longer equals the fallback, so the older edit wins (the scenario "Changed by an older Kombu").
- When an older Kombu turns an anytime chore, which it shows as a one-off task, into a weekly chore, the interval wins over the marker it kept.

A matching `ChoreSchedule.write` gives the three property values to store:
- `Every`: the interval, no months, no marker.
- `InMonths`: the fallback interval, the months, no marker.
- `Anytime`: only the marker.

*Alternatives:*
- Encoding everything in `X-KOMBU-INTERVAL` (for example `MONTHS:4,10` or `ANYTIME`): older versions would read it as unreadable and show a one-off task even for fixed months. Separate properties with a fallback interval keep fixed-month chores working in older versions.
- An `RRULE` with `BYMONTH`: rejected for the same reason as in household-chores D3, because other apps would repeat from the old due date and show the chore as recurring.

### D2 Month arithmetic in `FixedMonths`

`FixedMonths` holds a non-empty set of `java.time.Month`. It works on the first days of the chosen months, called month starts:
- **`nearestStart(day)`**: the month start nearest to the day, looking at the year before, the same year and the year after. On a tie it takes the later one.
- **`nextDue(done)`**: the first month start after `nearestStart(done)`.
- **`nextFrom(today)`**: the first month start after today. It is the default due date of a new or changed chore. On a month start itself, it gives the next one, so a chore added on 1 April is not due at once.
- **`lastDone(due)`**: the latest month start before the first day of the month of `due`. This also gives a sensible length when an older Kombu set a due date that is not a month start (the scenario "A due date off the months").
- **`fallback()`**: the shortest gap in months between two consecutive chosen months, counting round the year end, as a `ChoreInterval` in months. A single month gives `P12M`.
- **`format()` / `parse()`**: month numbers in ascending order without duplicates, separated by commas. Parsing ignores spaces and duplicates, and refuses an empty list or a number outside 1–12.

The first day of the month is fixed. It matches what the former chore app showed for the same chore (due on 1 April).

### D3 Urgency by schedule

`Urgency.of` takes a `ChoreSchedule` instead of a `ChoreInterval`:
- `Every`: unchanged.
- `InMonths`: `lastDone = months.lastDone(due)`, with the same formula `days(lastDone, today) / days(lastDone, due)`.
- `Anytime`: no urgency.

A chore without `DUE` still counts as due today for `Every` and `InMonths`. `RoomProgress.of` keeps taking the urgencies, so anytime chores drop out of progress and the due count on their own.

### D4 Properties in `caldav-client`

`VTodoChores.kt` gets two accessors next to `interval`:
- `months: String?` for `X-KOMBU-MONTHS`, raw text;
- `isAnytime: Boolean` for `X-KOMBU-ANYTIME:1`, where `false` removes the property.

Parsing into `FixedMonths` stays in `chores`, as it does for the interval. The `caldav-client` tests cover writing, clearing, and keeping the values through a summary change.

### D5 Local columns and migration 7 → 8

The `tasks` table gets two columns, extracted from the shown version like `choreInterval`:
- `choreMonths` (nullable text);
- `choreAnytime` (boolean, default 0).

`kind` becomes `CHORE` whenever `ChoreSchedule.read` returns a schedule.

A device that ran an older version may already hold rows pulled from the server that carry the new properties, with kind `ONE_OFF`. The migration cannot parse iCalendar in SQL. So after the migration, a one-time step in `data` re-extracts the chore columns of every row whose stored text contains `X-KOMBU-MONTHS` or `X-KOMBU-ANYTIME`, found with `LIKE`. It runs on the first open at version 8, from the same place that already prepares the database before the first query. It writes only the extracted columns and creates no pending change.

"Last done" of an anytime chore comes from a query: the largest `completedAt` of the completion entries with `relatedUid` equal to the chore's UID. `Chore` gets the fields `schedule: ChoreSchedule?` (replacing `interval`) and `lastDone: LocalDate?`. A chore is a one-off task when `schedule` is null.

### D6 Tick, save and undo by schedule

`ChoreRepository.tick`:
- `Every`: the due date becomes `interval.next(today)`, as before.
- `InMonths`: the due date becomes `months.nextDue(today)`.
- `Anytime`: the chore task is not written at all. Only the completion entry is inserted, and `Tick.after` equals `Tick.before`, so undo only removes the entry.
- One-off task: completed, as before.

`dueFromTick` is set for `Every` and `InMonths`.

`restoreEarlier` restores the earlier `DUE` for any chore with a schedule other than anytime.

Saving from the sheet (`ChoreValues`) carries the schedule. `applyValues` writes the three properties through `ChoreSchedule.write`, and sets `DUE` for `Every` and `InMonths`, or removes it for `Anytime`.

### D7 Reconcile: every schedule, and no second entry

`ChoreReconcile.isCompletedChore` accepts any task with a schedule. When it reopens one:
- `Every`: as before, the later of the current due date and the completion day plus the interval.
- `InMonths`: the later of the current due date and `months.nextDue(completion day)`.
- `Anytime`: reopened with `DUE` removed.

Before it inserts its entry, the reconcile checks the local rows for a completion entry with `relatedUid` equal to the chore's UID and `completedAt` equal to the completion time, compared to the second. If one exists, it inserts nothing.

This covers an older Kombu ticking an anytime chore it shows as a one-off task. The older version completes the chore and writes its own entry with a person, both at the same instant. The rule keeps that entry, with its person, and avoids a second one without a person. Two newer devices still meet on the deterministic UID, as before.

### D8 The chore sheet

`ChoreDraft` gets:
- `plan: PlanKind` (`EVERY`, `MONTHS`, `ANYTIME`);
- `months: Set<Month>`.

`count` and `unit` stay. The sheet shows the following controls:
- **Plan choice:** a segmented button with three options, under "How often".
- **Every:** the existing count field and unit buttons.
- **Months:** twelve filter chips in two rows of six. Their labels come from `Month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)`, so no month name is in the code (R5). Saving is disabled while no month is chosen, and a supporting text asks for at least one.
- **Anytime:** no further field, and no due date.

The default due date follows the spec:
- `Every`: one interval from today.
- `Months`: `months.nextFrom(today)`. An existing chore on fixed months keeps its due date while its months do not change.

The due picker stays as it is for the first two kinds.

A one-off task opened in the sheet still starts as a weekly chore. A catalog suggestion always starts as `EVERY`.

### D9 Rows in a room

- **A chore on fixed months** shows its level, due date and months, for example "Due · 1 Apr · in April and October". The month names are joined with the existing list separator resources (`JoinedText`).
- **An anytime chore** shows no bar. Its text is "Anytime · last done 20 May", or "Anytime · never done". Its tick button is the same as for other chores.
- **Order:** chores with an urgency first, then anytime chores by name, then one-off tasks. The room query keeps sorting chores in SQL and the final order is applied in Kotlin, as the urgency already is.

## Risks / Trade-offs

- [Some devices still run an older Kombu] →
  - Fixed-month chores fall back to an interval there.
  - Anytime chores appear as one-off tasks there. Ticking one completes it, and the newer device reopens it on its next sync without a second entry (D7).
  - The release notes say to update every device of the household.
- [An older Kombu edits a fixed-month chore and sets a due date off the months] → Urgency stays sensible through `lastDone` (D2). The next tick on a newer device puts the due date back on a month start.
- [The one-time re-extraction after the migration] → It reads only rows found by `LIKE` on two property names and writes only local columns. A test opens a version 7 database holding such rows and checks their kind afterwards.
- [The tie rule and the nearest rule can surprise people] → They are spelled out in the spec scenarios. Most fixed-month chores are a few times a year, where "done a bit early or late counts for the nearest month" is what people expect.

## Migration Plan

1. Order the archives: archive `household-chores` (after its device check 7.2) before this change, so that the deltas of both capabilities apply to existing main specs.
2. Room migration 7 → 8, with an exported schema file `8.json` and a migration test, then the re-extraction step (D5).
3. No server migration. Existing chores keep their properties. Chores of the new kinds exist only after a user creates or changes one.
4. Rollback: an older APK reads fixed-month chores as interval chores and anytime chores as one-off tasks. Nothing on the server has to be undone.

## Test Strategy

- **`chores` (JVM):** `FixedMonths` covers:
  - the nearest start round the year end, on a tie, and on a month start;
  - `nextDue`, `nextFrom`, `lastDone` with a due date off the months;
  - the fallback for one, two and uneven months;
  - parsing and formatting.

  `ChoreSchedule.read` and `write` get a table of precedence cases. Urgency is tested for every schedule.
- **`caldav-client` (JVM):** the new accessors, clearing them, and keeping them after another app's change.
- **`data` (JVM, Robolectric for Room):**
  - the migration 7 → 8 and the re-extraction;
  - `tick`, `undo` and save for each schedule;
  - "last done" from completion entries;
  - room order and progress with anytime chores.
- **`sync` (JVM against `test-caldav-server`):**
  - reconcile of completed fixed-month and anytime chores;
  - no second entry after an older-style one-off tick;
  - two devices still yielding one entry.
- **`app` (Robolectric Compose):**
  - the sheet's plan choice, month chips, disabled saving without a month, and no due picker for anytime;
  - rows of both kinds, in English and German.
- **Device:** a short check on the phone, with the maintainer's OK. Create one chore of each kind, tick it, undo it, and look at both kinds in Nextcloud Tasks.

The new code sits in modules that already enforce coverage thresholds. The tests above keep them met without lowering any gate.
