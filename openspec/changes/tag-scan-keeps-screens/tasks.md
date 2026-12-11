# Tasks

## 1. Scans close nothing

- [x] 1.1 `Route.Household` becomes a data class with `attempt`; update `Area.root`, `again()`, `KombuApp.kt`, `ScreenKeys.kt`, the household entry (own key for `openFrom`) and the tests (design D1). Verify: `RouteSavingTest` restores a household area saved as data object; existing tests pass.
- [x] 1.2 `showHouseholdFromOutside()` opens a household area on top unless one is on top (design D1). Verify with JVM tests: on top, further down with screens above, absent; all keys stay distinct.
- [x] 1.3 `HouseholdViewModel.takeRequests()`, called by the household screen (design D2). Verify: view model tests call it; a Robolectric test shows that a scan reaches the household area on top when another lies below. Result: no view model test reads scans directly; `aTagScannedOverSettingsAboveTheHouseholdOpensAnotherOnTop` shows the household area on top asking.
- [x] 1.4 Robolectric tests for "Where a scan shows the household area": settings above the household area, and the editor with an unsaved name. Update the scan tests that expected closing. Verify: they pass, and the editor test fails with the old closing. Result: with the old closing, the rename fix and the loud reload put back, all six new behaviour tests fail.

## 2. Room tag and the rename dialog

- [x] 2.1 A scanned room closes the rename dialog; the rename field is keyed on its room (design D3). Verify with a Robolectric test: rename dialog of `Bath` open, scan `Kitchen`: the dialog is gone, `Kitchen` is open, nothing is renamed.

## 3. Smaller findings

- [x] 3.1 `talk()` maps `SecurityException` and `IllegalStateException` to `LOST` (design D4). Verify by review; the exceptions cannot be produced on the JVM.
- [x] 3.2 `TagWriting` checks the NFC state again while it says NFC is off. Verify with `ChoreTagMakeTest`: turn the fake writer's availability on while the message shows, and writing starts.
- [x] 3.3 A link too long for a QR code shows `tag_qr_too_long` (en, de) and no share button. Verify with `QrCodesTest` and `ChoreTagMakeTest`.
- [x] 3.4 The chore list and plan calendar choices reload quietly after sharing. Verify with view model tests: lists stay during the reload and after a failed one. Result: verified with a Robolectric test in `ChoreListSharingTest` (back from sharing while offline keeps the lists) rather than a view model test; the plan calendar choice has the same code.

## 4. Integration

- [x] 4.1 Run `./gradlew check` and verify every quality gate is green, with no new baseline or suppression.

## 5. Findings of the review high over the change

- [x] 5.1 The area bar shows only when the back stack holds just an area's root (design D5). Verify with a Robolectric test: a room tag over the recipe list opens a household area without the area bar; back to the recipe list shows it again; the test fails with the old area bar.
- [x] 5.2 Only the household area on top of the back stack takes scans (design D2). Verify: the scan tests pass. Result: the race during a transition cannot be shown in Robolectric, where the screens in a transition expose no semantics; covered by review.
- [x] 5.3 The NFC check runs only while the activity is resumed, and writing is keyed on whether NFC is on (design D4). Verify: `ChoreTagMakeTest` passes.
- [x] 5.4 `tag_qr_too_long` names the link, not the name (en, de). Verify: `ChoreTagMakeTest` waits for the new text.
- [x] 5.5 A quiet load leaves the spinner and error of a load the user started (design D4). Verify: `ChoreListSharingTest` passes.
- [x] 5.6 Run `./gradlew check` and verify every quality gate is green, with no new baseline or suppression.

## 6. Findings of the second review high

- [x] 6.1 A root on top shows the app's messages only in its own host, also without the area bar (design D5). Verify by review: only one host for the app's messages is composed.
- [x] 6.2 A root on top without the area bar keeps its input clear of the system navigation (design D5). Verify by review; Robolectric has no navigation bar inset.
- [x] 6.3 A household area above other screens has a back arrow when no room is open (design D5). Verify: `aHouseholdAboveOtherScreensOffersNoAreaBar` leaves by the arrow.
- [x] 6.4 The NFC state is checked each second while resumed and read afresh on resume (design D4). Verify: `ChoreTagMakeTest` passes.
- [x] 6.5 A quiet load that succeeds while no user load runs clears an old error (design D4). Verify: `ChoreListSharingTest` passes.
- [x] 6.6 Run `./gradlew check` and verify every quality gate is green, with no new baseline or suppression.

## Workflow follow-up

- Review at level high, archive, then tag v0.2.0-dev.22 with a review high over everything since v0.2.0-dev.21.
