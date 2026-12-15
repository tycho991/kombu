# Proposal

## Why

A room's chores are list rows with a check button on the left, a line such as "Overdue · due Jan 1, 2026 · every 14 days" and a thin bar under it. On a phone the check button takes width, the bar is easy to miss, and an absolute date makes the reader work out how late a chore is. The maintainer compared eight mockups (the mockup canvas of the room screen with swipe to tick off, variant K) and chose rounded tiles that fill with their urgency, grouped into due and upcoming chores, ticked off by a swipe to the right.

## What Changes

- A room shows its chores as rounded tiles in place of list rows. The tile's background fills from the left with the chore's urgency, in the color of its level; it replaces the bar.
- The tile's second line names the level, then the due date relative to today ("Overdue · 347 days ago · every 14 days", "Fine · in 6 days · every 10 days"; in German "Überfällig · seit 347 Tagen · alle 14 Tage"). The level word has the level's color.
- The room groups its chores under headings: "Due" (levels due and overdue, with their number), "Upcoming" (fine and soon), "Anytime" and "One-off". Empty groups are left out. The order inside and across the groups stays as today.
- A swipe to the right ticks a chore off at once, with the existing undo offer. Past the threshold the revealed area says "Release: done". A swipe to the left does nothing.
- **BREAKING (UI):** the check button on the left goes away. A tile offers the accessibility action "Mark … as done" instead, and the chore sheet that a tap opens gets a "Done" button.
- Tiles of a read-only list and tiles in conflict cannot be swiped and have no done action, as today.
- The first time a room with a chore that can be ticked off is shown, a hint says "Swipe right to tick off a chore" with "OK". After "OK" it never comes back on this device.

Out of scope:

- The room overview of the area (`Rooms`), the fairness view, the chore sheet's fields and the tag flow stay as they are.
- No action for a swipe to the left (decided by the maintainer).
- No confirmation before a swipe ticks off; undo covers mistakes (decided by the maintainer). A tag scan keeps its question.
- The dark theme gets the same tiles from the theme's colors; no separate dark design.

The change relies on the fixed decisions (Android, Kotlin and Compose, no Google Play Services) and on R2 (an accidental tick is undone without loss), R3 (urgency, not deadlines, drives the screen) and R5 (all new words in `values/` and `values-de/`, counts as plurals). It needs no new dependency: the swipe uses `anchoredDraggable` from Compose Foundation, which Kombu already uses through the Compose BOM.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `household-chores`: "Urgency of a chore" and "Ticking off a chore" speak of a filling tile instead of a bar; new requirements "Due date relative to today", "Groups in a room", "Swiping a chore to tick it off", "Ticking off without a swipe" and "Swipe hint".

## Impact

- `ui/household/HouseholdRooms.kt`: `RoomChores` and `ChoreRow` become grouped tiles with a swipe; `choreDetails` gets the relative due date, which the question after a tag scan shares.
- `ui/household/ChoreTexts.kt`: a text for the due date relative to today.
- `ui/household/ChoreSheet.kt`: a "Done" button for an existing chore in a list that can be changed.
- `ui/household/HouseholdScreen.kt`: the hint and the done action wired to `HouseholdViewModel.tick`.
- A new preference for the hint, in a small DataStore `household` wired in `AppContainer`.
- `values/strings.xml`, `values-de/strings.xml`: group headings, relative due texts (plurals), "Release: done", the hint, "Done".
- Tests: `HouseholdRoomsTest` and the other household UI tests that tick off through the check button move to the accessibility action; new tests for the groups, the swipe, the hint and the sheet button.
