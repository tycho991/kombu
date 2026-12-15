# Design

## Context

A room is drawn by `RoomChores` in `ui/household/HouseholdRooms.kt`: a `LazyColumn` of `ChoreRow`s, each a Material `ListItem` with a check `IconButton` (content description `household_tick`, "Mark “%1$s” as done"), a line from `choreDetails()` (level, absolute due date from `dueText()`, schedule) and a `LinearProgressIndicator` filled with `Urgency.fill`. A tap opens the chore sheet in an editable list, or the conflict dialog for a chore in conflict. Ticking off goes through `HouseholdViewModel.tick()`, which holds the undo offer (`ticked`) and syncs when the offer ends. `RoomChores` gets the chores already in the order of the spec "Rooms with progress".

The household UI tests tick off through one helper, `HouseholdTestBase.tick()`, which clicks the node with that content description. Many of them assert the texts of the row.

The look was chosen on the mockup canvas of the room screen, variant K; see proposal.md for the why.

## Goals / Non-Goals

**Goals:**

- One tile composable that carries the fill, the line, the swipe and the accessibility action, so the three ways to tick off share one path to `HouseholdViewModel.tick()`.
- Grouping as a pure function that tests on the JVM can check without Compose.
- The tests keep one tick helper; only its body changes.

**Non-Goals:**

- No change to `HouseholdViewModel.tick()`, the undo offer, the sync or the stored data.
- No sticky headings, no animation of chores moving between groups beyond what `LazyColumn`'s `animateItem()` gives.
- No custom gesture code beyond Foundation's `anchoredDraggable` and a positional fling.

## Decisions

### D1 The tile draws the urgency behind its content

The tile is a `Box` clipped to a 16 dp rounded shape, with 12 dp outer margin. Its background is `surfaceContainerHigh`; `drawBehind` paints a rectangle from the start edge over `Urgency.fill` of the width (from the right in right-to-left layouts), in the fill color of the level: `primaryContainer` for fine, `tertiaryContainer` for soon, `errorContainer` for due and overdue. Anytime chores and one-off tasks have no fill. The line's level word keeps the existing `levelColor()` and medium weight; the rest of the line is `onSurfaceVariant`.

The tile keeps the semantics of a progress bar (`progressBarRangeInfo` with `Urgency.fill`), so TalkBack still reads the urgency and the tests can still check how full a tile is, as they checked the bar.

Alternatives: a `LinearProgressIndicator` stretched behind the content (it draws its own track and gap, and cannot be clipped to the tile's shape cleanly); a gradient brush with a hard stop (the same drawing with more code).

### D2 Groups from a pure function

`roomGroups(chores: List<Chore>): List<ChoreGroup>` in a new file `ui/household/RoomGroups.kt` splits the already sorted chores into `DUE` (urgency level due or overdue), `UPCOMING` (any other chore with an urgency), `ANYTIME` and `ONE_OFF`, keeps their order, and drops empty groups. A regular chore without an urgency, which the data does not produce today, goes to `UPCOMING` at the end, so no chore is ever hidden. `RoomChores` emits a heading item per group (keyed by the group) and the tiles under it (keyed by `localId`, as now). The heading of `DUE` carries the number through a plural string.

Alternative: grouping inside the composable. Rejected because the edge cases (empty groups, a chore without urgency) are easier to test as plain Kotlin.

### D3 The swipe settles by position alone

Each tile that can be ticked off sits in a box with Foundation's `anchoredDraggable` and two anchors: at rest, and at the end edge (the tile's width). Tiles of a read-only list and chores in conflict get no box. The box drags only towards the end edge; in a right-to-left layout that is the left (`reverseDirection`), and the hint says so. The threshold is 40 % of the tile's width. When the finger is lifted, a fling behavior of our own sends the box to the end if it stands past the threshold and back otherwise, whatever the speed, so a fast flick short of the threshold never ticks off. The revealed area is green (`Color` from the theme's tertiary family is not green enough; a fixed pair of greens in `ui/theme`, light and dark, that pass 4.5:1 against white text) with the check icon and "Done", which turns into "Release: done" and a darker green while the box stands past the threshold. Crossing it gives `HapticFeedbackType.GestureThresholdActivate`. Label, haptic and tick all go by the box's own position. The box goes to its anchor with a targeted animation started right after the release, so a touch on a sliding tile catches it, as with Material's own swipe; that touch then does not scroll the list.

When the box settles at the end, the tile calls `onTick` and snaps back, because the chore does not leave the room (except a one-off task): it moves to its new place with a fresh tile. The state is remembered per `localId`, so a tile that moved does not keep an old offset.

Alternative: Material 3's `SwipeToDismissBox`, used first. Its box also settles at the end after a fast flick that never reached the positional threshold, by a velocity threshold that cannot be changed, and its way to reject that (`confirmValueChange`) is deprecated; following the finger from outside to tell the two apart missed edge cases in review.

### D4 Ticking off without a swipe

The tile adds `CustomAccessibilityAction(household_tick)` when it can be ticked off; the existing string stays the label. The tile stays clickable to open the sheet or the conflict dialog, as the row was.

`ChoreSheet` gets `onDone: (() -> Unit)?`, non-null for an existing chore in an editable list without conflict (a chore in conflict opens the conflict dialog, not the sheet). The sheet shows "Done" as a full-width `FilledTonalButton` with the check icon above the fields, because the button row at the bottom already holds Save, Delete and Make tag. Like Make tag, "Done" is enabled only while the fields are unchanged, so a tap never drops an edit silently (R2); the sheet closes and the tick goes through `HouseholdViewModel.tick()`.

### D5 The hint lives in a new `household` DataStore

`HouseholdPreferences` wraps a Preferences DataStore named `household` with one key, `swipe_hint_seen`, created in `AppContainer` like `BrowsePreferences`. `HouseholdViewModel` exposes it in `HouseholdUiState` (`swipeHint: Boolean`, true until seen) and offers `dismissSwipeHint()`, and `HouseholdPreferences` hides it until the app restarts also when storing fails, so "OK" always works. `RoomChores` shows the hint as its first item, a tonal card with the text and "OK", when the hint is not seen, the list is editable and the room has at least one tile that can be swiped. Until the DataStore has answered, the hint is not shown, so it never flashes for a user who dismissed it.

Alternative: a key in `ShoppingPreferences`, which already exists. Rejected because its name and file belong to the shopping list.

### D6 The relative due date

`relativeDueText(due, today)` in `ChoreTexts.kt` returns "today", "tomorrow", "in %d days" or "%d days ago" (German "heute", "morgen", "in %d Tagen", "seit %d Tagen"), the counted ones as plurals. `choreDetails()` uses it in place of `dueText()` for the tile; `dueText()` stays for its other callers. The tile's line is an `AnnotatedString` whose first segment, the level word, has the level's color and medium weight; the segments are joined with the existing separator, so the line reads "Overdue · 347 days ago · every 14 days". The question after a tag scan shows the same parts through `choreDetails()`, so it gives the relative due date too; the chore sheet keeps the absolute date from `dueText()`.

### Offline and failure modes

Nothing here talks to the server. Ticking off keeps its path, which works without network and uploads when the undo offer ends. If the `household` DataStore cannot be read, the hint is not shown; if writing "seen" fails, the hint may come back on the next start, which is harmless.

### Test strategy

- JVM: `RoomGroupsTest` for the groups, their order, empty groups and a chore without urgency.
- Robolectric Compose tests in `app/src/test/.../ui/household`:
  - `HouseholdTestBase.tick()` performs the custom accessibility action instead of clicking a button; existing tests keep using it.
  - A new `RoomTilesTest`: headings and the due count; the tile's line in English and German (`Überfällig · seit 347 Tagen · alle 14 Tage`); `swipeRight()` past the threshold ticks off and shows undo; a short swipe and `swipeLeft()` tick nothing; no swipe and no action in a read-only list and on a chore in conflict; the hint shows, "OK" hides it, and it stays hidden for a second activity on the same DataStore; no hint in a read-only list.
  - `HouseholdEditTest` gets the sheet's "Done", enabled only while unchanged.
  - Text assertions on the old absolute due date in existing tests move to the relative text.
- `HouseholdPreferences` gets a small Robolectric test of default and persistence, like `UpdatePreferences`.
- The coverage threshold of `app` is kept by these tests; nothing is excluded.
- Device: the feel of the swipe and the threshold on the maintainer's phone, including a swipe that starts near the left screen edge (see risks).

## Risks / Trade-offs

- [With gesture navigation, a swipe that starts at the left screen edge is Android's back gesture] → Tiles keep a 12 dp margin, and a swipe can start anywhere on the tile; the device check tries it. No system gesture exclusion, because Android limits it and it would weaken back on the whole screen.
- [A sideways move while scrolling ticks off by accident] → The swipe only starts after horizontal touch slop, the threshold is 40 %, and undo takes it back without loss.
- [The fill colors carry the level, which is hard for some color vision] → The level is also a word in the line, and the fill differs in lightness between fine/soon and due/overdue.
- [Robolectric does not run real gesture physics] → The swipe tests use `performTouchInput` with the test clock, including a fast short flick; the feel is left to the device check.
- [The check button that people know goes away] → The hint explains the swipe once, and the sheet offers "Done".

## Migration Plan

No data migration. The new DataStore file is created on first use. Rolling back to an older Kombu leaves the file unused.
