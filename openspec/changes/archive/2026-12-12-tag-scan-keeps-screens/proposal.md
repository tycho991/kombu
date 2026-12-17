# Proposal

## Why

The high review before v0.2.0-dev.22 found two ways a scanned tag can lose the user's work:

- When the household area is on the back stack, a scan closes every screen above it. Those screens skip their own back handling. A recipe editor with unsaved changes, a running link import or cooking mode is dropped without a question (R2). The spec chore-tags required this closing ("Where a scan shows the household area").
- A room tag scanned while the rename dialog of another room is open leaves the dialog open for the scanned room, with the old room's name in its field. Confirming it merges the scanned room into the other one.

The maintainer decided on 2026-12-11 that a scan closes nothing.

## What Changes

- A scanned tag shows the household area on top. If the household area is already on top, it stays. Otherwise a household area opens above the current screen, also when another one lies further down. Nothing on the back stack closes or moves, as for every other link from outside (spec navigation) and for taps since no-equal-keys.
- The household area gets an `attempt`, so that a second one shares no state with the one further down. Only the household area on screen takes a scanned tag, so a lower one never swallows it.
- A scanned room closes the rename dialog of the room open before. The chore sheet stays, because it may hold edits.
- Smaller findings of the same review:
  - Writing an NFC tag reports a lost tag also when Android throws `SecurityException` or `IllegalStateException`.
  - The write sheet notices NFC turned on from the quick settings.
  - A link too long for a QR code shows a message instead of crashing.
  - The list and calendar choices keep their lists while they reload after sharing.

Out of scope: asking before closing screens (rejected by the maintainer), and any change to how a scan asks about a chore.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `chore-tags`: "Where a scan shows the household area" no longer closes screens. "Scanning a room's tag" closes the rename dialog of another room. "QR code of a tag" says what happens when a link does not fit.

## Impact

- `ui/navigation/Route.kt`: `Household` becomes a data class with `attempt`. `again()` copies it.
- `ui/navigation/BackStack.kt`: `showHouseholdFromOutside()` opens a household area on top unless one is on top.
- `ui/HouseholdEntries.kt`, `ui/KombuApp.kt`, `report/ScreenKeys.kt`: use the entry's key, `is` checks.
- `ui/household/HouseholdViewModel.kt`: takes scanned tags only while its screen collects them (`takeRequests()`, called from the screen).
- `ui/household/HouseholdScreen.kt`: a scanned room closes the rename dialog of the room open before.
- `tags/NfcTagWriter.kt`, `tags/QrCodes.kt`, `ui/household/TagSheet.kt`, `ui/household/ChoreListsViewModel.kt`, `ui/plan/PlanCalendarsViewModel.kt`: the smaller findings.
- Strings: one new message for a QR code that does not fit (en, de).
- Design rules: R2. No new dependency, and no quality gate changes.
