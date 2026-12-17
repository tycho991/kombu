# Tasks

## 1. Spike

- [x] 1.1 With the maintainer's OK, show a QR code of `kombu://chore/test` on the computer screen and scan it with the Pixel's system camera; note in design.md whether the camera offers to open the link (and with which app chooser, if any). If it does not, pause and let the maintainer choose a fallback from the risk in design.md before starting group 5

## 2. Link

- [x] 2.1 Add `ChoreTagLink` (pure Kotlin, no Android types) that builds and parses `kombu://chore/<uid>` and `kombu://room/<name>` with percent-encoding, and verify with JVM tests for round trips with spaces, slashes, `+`, umlauts and long UIDs, and for rejected links (other scheme, unknown path, empty or malformed part) (spec "Links of chores and rooms", design D1)
- [x] 2.2 Teach `Intent.appLink()` the `NDEF_DISCOVERED` and `VIEW` intents with the `kombu` scheme, returning `AppLink.ChoreTag`, `AppLink.RoomTag` or `AppLink.UnknownTag`, add both intent filters, `android.permission.NFC` and the optional NFC feature to the manifest, and verify with Robolectric tests for an NDEF intent with a URI record, a VIEW intent, a non-Kombu NDEF record and a malformed `kombu://` link (design D2, D5)

## 3. Data

- [x] 3.1 Add `ChoreRepository.scan(listId, uid, person, now)` with `ScanResult` (`Done`, `JustDone`, `NotInList`, `Refused`) that ticks off through the existing tick in one transaction, and verify with Robolectric tests for a due chore, a chore not due yet, an anytime chore, a chore on fixed months, undo after a scan, a second scan after 5 and after 11 minutes, a completion by another person 3 minutes ago, a deleted chore, a one-off task with the UID, a chore in conflict and a read-only list (specs "Scanning a chore's tag", "A chore just done is not done twice", "Tags that lead nowhere", "Scans that cannot tick off", design D3)
- [x] 3.2 Add finding a room by name in the chosen chore list (none for tasks without a room), and verify with tests for an existing, a renamed and a missing room

## 4. Scanning in the app

- [x] 4.1 Add the app-wide `HouseholdRequests` holder and handle the tag links in `SignedInScreens`: return to `Route.Household` when it is on the back stack, else add it on top; never add a second one; and verify with Robolectric tests for the household area on top, a choice screen above it, cooking mode on top (back returns to cooking mode), two scans in a row, and Kombu started by the link (navigation delta, design D3)
- [x] 4.2 Let the household view model take a pending request once: tick off a chore request with the "<chore> done" snackbar and undo, show the messages for just done, not in the list and unknown tags, the refused-edit notice for refusals, and open the room of a room request; add the strings in `values/` and `values-de/`; and verify with Robolectric UI tests for every scenario of "Scanning a chore's tag", "A chore just done is not done twice", "Scanning a room's tag", "Tags that lead nowhere" and "Scans that cannot tick off", including no chosen list and a configuration change that does not repeat the request

- [x] 4.3 Ask before ticking off a scanned chore (maintainer's change of 2026-12-11): add `ChoreRepository.checkScan(listId, uid)` returning `Ready(chore)` or the existing results without storing anything, show the question "Mark <name> as done?" with the due date and "Done"/"Cancel" for `Ready`, tick off through `scan` only on "Done", and keep the messages without a question for just done, not in the list, unknown and refused; and verify with tests for checking without storing, confirming, cancelling, a completion that arrives while the question is open, two scans replacing the question, and the updated scenarios of "Scanning a chore's tag", "A chore just done is not done twice" and the navigation delta

## 5. Making tags

- [x] 5.1 Add the "Tag" action to the sheet of an existing chore (not a one-off task) and to the title bar of an open room (not the room for tasks without a room), opening the tag sheet with "Write NFC tag" only when the phone has NFC and "Show QR code"; add the strings in en + de; and verify with Robolectric UI tests for every scenario of "Making a tag" and "Phones without NFC"
- [x] 5.2 Add the `TagWriter` interface with the `NfcAdapter` reader-mode implementation (NDEF URI record, `Ndef` or `NdefFormatable`, off the main thread, ended when the sheet closes) and the write sheet's states (waiting, written, read-only, too small, not NDEF, lost, NFC off with a link to the system setting); and verify with Robolectric UI tests against a fake writer for every scenario of "Writing an NFC tag" and "NFC turned off" (design D4)
- [x] 5.3 Add ZXing `core` (Apache-2.0) to the version catalog and `app`, record it with its license where the project lists dependencies, draw the QR code with the name below it, and share it as a PNG through a `FileProvider`; and verify with a JVM test that the drawn code decodes back to the link (ZXing's reader in tests only) and a Robolectric test of the share intent with an image and no other text (spec "QR code of a tag", design D4, D5)

## 6. Integration

- [x] 6.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression
- [x] 6.2 On the Pixel, with the maintainer's OK: write an NFC tag for a chore and one for a room, scan them with Kombu open, closed and after unlocking the screen, undo a scan, scan twice within ten minutes, scan the QR code of a chore with the system camera, and scan a chore tag on the second household account; note the results without names of chores, rooms or people from the household (R4)
  Result (2026-12-11, Pixel 8 with Android 17, debug build): a QR scanner app opened `kombu://chore/test` in Kombu (task 1.1). Kombu wrote a chore tag (NTAG, NFC-A), but scanning it did nothing: the NFC service read the link and dispatched it nowhere, because from Android 17 it gives tags only to activities protected by `DISPATCH_NFC_MESSAGE`. Since c841e6f the invisible `NfcTagActivity` takes them (design D2); after that, scanning the chore tag with Kombu open, twice in a row, reached Kombu without any prompt from Android. During the check the maintainer changed one decision: a chore scan asks before ticking off (task 4.3, 3cc2c1a). The maintainer decided to skip the rest: the question on the device, the room tag, undo, two scans within ten minutes, scans with Kombu closed and after unlocking, sharing the QR image, and the second household account. Findings from a later check on the phone become a new change.

## Workflow follow-up

- Code review at level high, then a dev release by the rules in AGENTS.md.
- Archive with `/openspec-archive-change chores-by-tag`, then update the status doc "Kombu – Projektstatus".
