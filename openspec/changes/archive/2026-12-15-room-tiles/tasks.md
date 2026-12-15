# Tasks

## 1. Texts and groups

- [x] 1.1 Add `relativeDueText()` to `ChoreTexts.kt` with the strings and plurals for today, tomorrow, in N days and N days ago in `values/` and `values-de/`, and use it in `choreDetails()` with the level word as a colored first segment (design D6). Verify with a Robolectric test in English and German (`Overdue · 347 days ago · every 14 days`, `Überfällig · seit 347 Tagen · alle 14 Tage`, today, tomorrow, one day) and update the existing household tests that asserted the absolute due date; `./gradlew :app:testDebugUnitTest --tests '*household*'` is green.
- [x] 1.2 Add `roomGroups()` and `ChoreGroup` in `ui/household/RoomGroups.kt` (design D2), plus the heading strings "Due" (plural with the number), "Upcoming", "Anytime" and "One-off" in English and German. Verify with a JVM test `RoomGroupsTest`: order kept, empty groups dropped, due and overdue together, a regular chore without urgency in Upcoming.

## 2. Tiles

- [x] 2.1 Replace `ChoreRow` with a tile that fills with the urgency from the start edge in the level's fill color and keeps the progress semantics, and emit the group headings in `RoomChores` (design D1, D2). Verify with Robolectric tests for the headings with the due count, a tile's progress (empty after a tick, full when overdue), no fill on anytime and one-off tiles, and the existing room order tests.
- [x] 2.2 Remove the check button; add the custom accessibility action "Mark “…” as done" on tiles that can be ticked off, and none in a read-only list or on a chore in conflict (design D4). Change `HouseholdTestBase.tick()` to perform the action, and verify that all household UI tests pass with it, plus a test that a read-only list's tiles have no action.

## 3. Swipe

- [x] 3.1 Wrap each tile that can be ticked off in a start-to-end swipe box with a 40 % threshold, the green area with "Done" turning into "Release: done", haptic feedback at the threshold, and a reset after the tick (design D3); add the strings and the two greens (light and dark) in English and German. Verify with Robolectric tests: a swipe right past the threshold ticks off and shows undo; a short swipe and a swipe left tick nothing; no swipe in a read-only list and on a chore in conflict.

## 4. Sheet

- [x] 4.1 Add `onDone` to `ChoreSheet` with a full-width "Done" button above the fields for an existing chore in an editable list, enabled only while the fields are unchanged, wired to `HouseholdViewModel.tick()` and closing the sheet (design D4); add the string in English and German. Verify in `HouseholdEditTest`: "Done" ticks off and shows undo; it is disabled after a field changed; a new chore's sheet has no "Done".

## 5. Hint

- [x] 5.1 Add `HouseholdPreferences` on a DataStore `household` with `swipe_hint_seen`, wire it in `AppContainer` and `HouseholdUiState`, and add `dismissSwipeHint()` (design D5). Verify with a Robolectric test of the default and persistence.
- [x] 5.2 Show the hint as the first item of a room with a tile that can be swiped, with "OK", in English and German (design D5). Verify with Robolectric tests: shown on first open, gone after "OK" and for a new activity on the same DataStore, not shown in a read-only list.

## 6. Checks

- [x] 6.1 Run `./gradlew build` (tests, coverage thresholds, detekt, ktlint, Android Lint, warnings as errors) and verify it is green, and that CI is green on the pushed commit.
- [x] 6.2 With the maintainer, check on the phone: the look of a real room against variant K, the feel of the swipe and its threshold, a swipe that starts near the left screen edge with gesture navigation, the hint, "Done" in the sheet, TalkBack's action, and the dark theme. Note the results in this task.
  Result (2026-12-15): the maintainer checked v0.2.0-dev.25 and accepted the change without findings.

## Workflow follow-up

- Review the change at level high before the next dev tag, as AGENTS.md requires.
- Archive `room-tiles` after the maintainer's approval, syncing the delta of `household-chores`.
- Update the status doc "Kombu – Projektstatus".
