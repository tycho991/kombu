# Design

## Context

See proposal.md. `showHouseholdFromOutside()` in `BackStack.kt` either adds `Route.Household` or removes every screen above it (design D3 of chores-by-tag). `HouseholdViewModel` collects `HouseholdRequests.pending` in `viewModelScope` from its `init`. A household area further down the back stack keeps its view model alive and would take a scan meant for a household area on top. `HouseholdPanels` in `HouseholdScreen.kt` keeps the open room, the rename dialog, the catalog picker and the tag sheet in saved state. A scanned room sets only `openRoom`.

## Goals / Non-Goals

**Goals:**
- A scan never closes or moves a screen.
- Exactly the household area on screen takes a scanned tag.

**Non-Goals:**
- Merging two household areas, or bringing the lower one up. Both stay; back shows each in turn.

## Decisions

### D1 The household area opens on top unless it is on top

`Route.Household` becomes `data class Household(override val attempt: String = "")`. `Area.root` gives `Household()`. `showHouseholdFromOutside()` does nothing when a household area is on top. Otherwise it adds `Household()`, or `Household().again()` when an equal key is on the back stack (rule of no-equal-keys). `again()` copies it like any other route. The household area as root of its area keeps the empty attempt.

The household entry passes its own key to `openFrom` instead of `Route.Household`, so that taps in a second household area work. The area mapping in `KombuApp.kt` and `ScreenKeys` use `is Route.Household`.

*Alternative:* close the screens above only when none holds unsaved work. Rejected by the maintainer: two rules instead of one, and the list of screens with unsaved work would need upkeep.

### D2 Only the household area on screen takes a scan

`HouseholdViewModel` no longer collects requests in `init`. It offers `suspend fun takeRequests()`, which collects `pending` and handles each request it takes. `HouseholdScreen` calls it in a `LaunchedEffect` keyed on whether its entry is on top of the back stack, and only while it is. During a transition or a predictive back gesture a household area that is leaving or below is still composed; without the check it could take a scan meant for the one on top and lose it when it goes. Requests that arrive while no household area is on screen wait in `HouseholdRequests` until one is, as before.

### D3 A scanned room closes what belonged to another room

When `roomToOpen` arrives, the screen also sets `renaming = false`. The rename dialog's field is keyed on the room, so that a dialog for another room never shows an old name. The chore sheet stays open: it belongs to its chore, not to the room on screen, and closing it could drop the user's edits.

### D4 Smaller findings

- `talk()` in `NfcTagWriter.kt` also maps `SecurityException` and `IllegalStateException` to `LOST`. Both are thrown by a stale tag object; catching the two named types keeps detekt's rule against generic catches.
- `TagWriting` checks the NFC state each second while the activity is resumed (`repeatOnLifecycle`), so that turning NFC on or off in the quick settings shows. Writing is keyed on whether NFC is on, not on each change of the state, and reads the state afresh when Kombu comes back to the front. The activity does not pause for the quick settings, and a receiver for `ACTION_ADAPTER_STATE_CHANGED` would need registering and unregistering with the composition for the same effect.
- `QrCodes.modules()` returns `null` when ZXing throws `WriterException`. `TagQr` then shows the new string `tag_qr_too_long` and no share button. The string blames the link, not the name: a chore's link carries its UID, not its name.
- `ChoreListsViewModel.shown()` and `PlanCalendarsViewModel.shown()` reload quietly: lists already shown stay during the reload and also when it fails. A quiet load changes neither the spinner nor the error of a load the user started while that load runs; otherwise its fresh lists also clear an old error. A quiet load that fails because the sign-in expired stays quiet too: the household and plan areas point an expired sign-in out on their own.

### D5 The area bar shows only on an area's root as the only screen

Switching areas replaces the whole back stack. Once a household area can open above other screens, offering the area bar there would let one tap drop the screens below, editors with unsaved work included. `KombuApp` therefore shows the area bar only when the back stack holds just an area's root. A household area opened above other screens behaves like any other screen above a root: its top bar has a back arrow, and back leads down.

Two things the area bar did for a root stay: in its place a spacer of the system navigation's height keeps the household's input field clear of the navigation (design D2 of thumb-reach-layout), and the app's own messages still show only in the root's message host, never in a second one of the app.

## Risks / Trade-offs

- **[Two household areas on the back stack]** → Each is a screen of its own. Back shows the upper one, then what lay between, then the lower one. Both read the same chore list.
- **[A scan while a household area further down is the area's root]** → The new one opens on top without the area bar (D5); back returns to the root, which has it.
- **[Polling the NFC state]** → Only while the "NFC is off" message is shown, once a second; it stops when NFC is on or the sheet closes.

Test strategy:
- JVM: `BackStackTest`/`EqualKeysTest` for `showHouseholdFromOutside` (on top: nothing; further down: a fresh one on top, rest unchanged; absent: added), and `again()` for the household area. `QrCodesTest`: a link too long gives `null`. The view model tests of the choices: a quiet reload keeps the lists, also on failure.
- Robolectric (`ChoreTagScanTest`): the two scenarios of "Where a scan shows the household area"; a room tag while another room's rename dialog is open renames nothing; a scan reaches the household area on top when another lies below; a household area above other screens shows no area bar. The race of D2 during a transition cannot be shown in Robolectric: the screens in a transition expose no semantics, so it is covered by review. The existing scan tests that expected closing are updated. `ChoreTagMakeTest`: a too-long name shows the message.
- Device: none needed beyond what the scan tests cover; the NFC exceptions cannot be produced in tests.

## Migration Plan

Code-only. `Household` keeps a default for its new field, so saved back stacks restore it (covered in `RouteSavingTest`).
