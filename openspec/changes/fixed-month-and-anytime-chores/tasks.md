# Tasks

## 1. Schedules in the chore logic (`chores`, pure Kotlin)

- [x] 1.1 Add `FixedMonths` (non-empty set of `Month`) with KDoc (design D2). It provides `nearestStart`, `nextDue`, `nextFrom`, `lastDone`, `fallback`, `format` and `parse`. Verify with JVM tests:
  - the spec scenarios "Twice a year", "Once a year", "Done a little early", "Done late" and "Done far between";
  - a tie between two month starts takes the later one;
  - the nearest start across the year end, for example December 20 with the months January and July;
  - `nextFrom` on a month start gives the next one;
  - `lastDone` for a due date off the months (15 October with April and October gives 1 April);
  - the fallback for one month (`P12M`), two months, and uneven months such as 3, 4 and 10 (`P1M`);
  - parsing ` 10, 4,4` gives April and October;
  - `13`, `0`, an empty text and letters are refused.
- [x] 1.2 Add the sealed `ChoreSchedule` (`Every`, `InMonths`, `Anytime`) with `read(interval, months, anytime)` and `write()`, with KDoc (design D1). Verify with a table-driven JVM test of the precedence:
  - months with a matching fallback;
  - months with a changed interval (older Kombu edit, gives `Every`);
  - months with a missing interval;
  - unreadable months with an interval (the spec scenario "Unreadable months");
  - the marker alone;
  - the marker with an interval (gives `Every`);
  - nothing (one-off);
  - `write()` round-trips each case.
- [x] 1.3 Change `Urgency.of` to take a `ChoreSchedule`, returning no urgency for `Anytime` (design D3). Update `RoomProgress` callers and KDoc. Verify with JVM tests:
  - the spec scenarios "Fixed months" (91/183, fine) and "A due date off the months";
  - all existing interval urgency tests stay green;
  - a fixed-month chore without a due date counts as due.

  Run `./gradlew :chores:check`. Coverage, detekt and ktlint must stay green.

## 2. Properties in CalDAV (`caldav-client`)

- [x] 2.1 Add the accessors `VTodo.months` (`X-KOMBU-MONTHS`, raw text) and `VTodo.isAnytime` (`X-KOMBU-ANYTIME:1`, `false` removes it) to `VTodoChores.kt`, with KDoc (design D4). Verify with JVM tests for the modified spec requirement "Chore and completion properties": the scenarios "Chosen months" and "Anytime marker", and that both properties survive a summary change by another app. Run `./gradlew :caldav-client:check`.

## 3. Local storage (`data`)

- [x] 3.1 Add the columns `choreMonths` and `choreAnytime` to `TaskEntity`. Fill them in `TaskMapping`, and derive `kind = CHORE` from `ChoreSchedule.read` (design D5). Write the Room migration 7 → 8 and export schema `8.json`. Verify:
  - a migration test from a version 7 database;
  - a mapping test where a task with only `X-KOMBU-ANYTIME:1` is a `CHORE` and a task with `X-KOMBU-MONTHS:4,10` keeps its months.
- [x] 3.2 Add the one-time re-extraction after the migration (design D5). It finds rows whose stored text contains `X-KOMBU-MONTHS` or `X-KOMBU-ANYTIME` with `LIKE` and rewrites only their extracted columns. Verify with a test: a version 7 database holding such a row with kind `ONE_OFF` reads it as a `CHORE` after opening, with no pending change and an unchanged `localChangeSeq`.
- [x] 3.3 Replace `Chore.interval` with `schedule: ChoreSchedule?` and add `lastDone: LocalDate?`, taken from the newest `completedAt` of the completion entries with the chore's UID. Order rooms as: chores with urgency, then anytime chores by name, then one-off tasks. Exclude anytime chores from progress and the due count. Verify with JVM tests:
  - the spec scenarios "Order in a room" and "Anytime chores do not count";
  - "Last done of an anytime chore" (done before, never done).
- [x] 3.4 Make `ChoreRepository.tick`, `undo`/`restoreEarlier` and save (`ChoreValues`, `applyValues`) work by schedule (design D6). Verify with JVM tests:
  - the spec scenarios "Ticking off a chore on fixed months" (9 December → 1 April) and "Ticking off an anytime chore" (completion recorded, chore unchanged, undo removes only the entry);
  - the existing interval and one-off tick tests stay green;
  - the scenarios "From interval to anytime" (loses `DUE` and interval, gains the marker, keeps entries) and "From anytime to months" (`X-KOMBU-MONTHS:1,7`, `P6M`, due 1 January);
  - "Twice a year" on save.

  Run `./gradlew :data:check`.

## 4. Sync (`sync`)

- [x] 4.1 Extend `ChoreReconcile` to every schedule (design D7). For `InMonths` the due date is the later of the current one and `nextDue(completion day)`. For `Anytime` the chore is reopened with `DUE` removed. No entry is inserted when one with the chore's UID and the same `completedAt` to the second exists. Verify with JVM tests against `test-caldav-server`:
  - a fixed-month chore completed elsewhere is reopened with the right due date;
  - an anytime chore completed elsewhere is reopened without `DUE`;
  - the spec scenario "Ticked off by an older Kombu" leaves only the older entry with its person;
  - "Two devices see it" still leaves one entry;
  - the existing reconcile tests stay green.

  Run `./gradlew :sync:check`.

## 5. Chore sheet and rooms (`app`)

- [x] 5.1 Extend `ChoreDraft` with `plan` and `months`. Add the plan choice (segmented button: every, in months, anytime), the twelve month chips with locale short names, the hint and disabled saving without a month, and no due picker for anytime. Set default due dates as in design D8. Add the strings to `values/` and `values-de/`. Verify with Robolectric Compose tests:
  - the spec scenarios "Months without a choice" and "Anytime has no due date";
  - "Twice a year" through the sheet (default due 1 April on 9 December);
  - an existing fixed-month chore keeps its due date while its months stay;
  - a catalog suggestion still opens as "every";
  - month chips show German short names under `de`.
- [x] 5.2 Show both kinds in room rows (design D9). Fixed months show the level, due date and months joined with the list separator. Anytime shows "last done" or "never done", with no bar. Add the strings in English and German. Verify:
  - Robolectric tests for both rows in English and German;
  - the order with anytime chores in a room;
  - TalkBack descriptions name the plan, for example "anytime, last done 20 May".

  Run `./gradlew :app:check`. Lint, detekt and coverage must stay green.

## 6. Integration and device check

- [x] 6.1 Run `./gradlew check` on the whole build and confirm CI is green on the pushed commit.
- [x] 6.2 Device check on the Pixel with a build of this change, only with the maintainer's OK, and restore the screen timeout afterwards:
  - create one chore on fixed months and one anytime chore;
  - tick both, then undo once;
  - look at both in Nextcloud Tasks (date or open task).

  Record the result in this task.

  Done by the maintainer on 2026-12-09 on the Pixel with the release build v0.2.0-dev.18, which they reported as done.

## Workflow follow-up

- Archive `household-chores` before this change (its device check 7.2 first), so that the deltas of `household-chores` and `caldav-tasks` apply to existing main specs.
- Then convert the household's two chores that this change was made for: a seasonal chore to fixed months, and a whenever-needed chore to anytime.
- Archive this change after review and the device check.
