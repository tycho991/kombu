# Design

## Context

See proposal.md for the motivation. The relevant current state:

- A chore is a VTODO of the chosen chore list; its task keeps the iCalendar `UID`, which is the same for every member, while the address of the list differs per account (the owner sees `…/calendars/sam/haushalt/`, a member `…/calendars/alex/haushalt_shared_by_sam/`).
- A room is no object of its own: it is the first category of its chores (spec household-chores, "Renaming a room").
- Completion entries are tasks with `kind = DONE`, `relatedUid`, `completedAt` and the person; `TaskDao.lastDoneOf` already finds the newest completion per chore.
- Ticking off goes through `ChoreRepository.tick(localId, person)` and is undone with `undo(tick)`; the household view model shows a `TickNotice` snackbar with undo and the notices for refused edits.
- Links from outside reach `MainActivity` (launch mode `singleTask`) as an `AppLink`, read in `onCreate` and `onNewIntent`, and `SignedInScreens` handles each once.
- The household area keeps the open room as screen state (`HouseholdPanels.openRoom`), not as a route.
- The maintainer decided on 2026-12-07: own scheme `kombu://`, scan ticks off at once with undo, also when not due, a ten-minute guard against double scans, tags for a chore or a room, Kombu writes NFC tags and shows QR codes, no scanner library, no Play Services, and whether the Pixel camera opens a `kombu://` QR code is checked during implementation.
- The maintainer changed one decision on 2026-12-11, during the device check: a scan of a chore tag asks before ticking off, with "Done" and "Cancel"; the messages for a chore just done, a tag that leads nowhere and a refused edit stay as they are, without asking.

## Goals / Non-Goals

**Goals:**
- One tag per chore or room that works for every member of the household and survives renaming the chore.
- A scan that works with Kombu closed, offline, and from any screen, without losing the screens below.
- Reading through Android's own NFC dispatch and the system camera, so Kombu asks for no camera permission.

**Non-Goals:**
- Reading QR codes inside Kombu (see Risks for the fallback decision).
- Remembering which tags were written, locking tags, or Android Application Records.
- Changing how ticking off, completions, undo or fairness work.

## Decisions

### D1 Link form

```
kombu://chore/<UID, percent-encoded>
kombu://room/<room name, percent-encoded>
```

The link names the chore by its UID only, not by its list. The note of 2026-12-07 said "list + chore UID"; the list was dropped because its address differs per account, so a link with the list would only work on the phone that wrote it, while the UID is the same for everyone and unique by RFC 5545. A room is named by its name, because a room has no other identity; renaming the room makes its tags lead nowhere (spec chore-tags, "Tags that lead nowhere"), which Kombu says when they are scanned. Tasks without a room have no room tag.

`ChoreTagLink` in the pure Kotlin module `chores` builds and parses links, so it is tested on the JVM (AGENTS.md: parsers live in pure modules). Unknown paths, empty or malformed parts and other schemes give no link; a `kombu://` link that does not parse becomes `AppLink.UnknownTag`.

Alternatives: an `https://` link would make every camera open it, but Kombu has no domain of its own and a server address in the tag would break R4 and the fixed decision of no own backend. A link with an own id stored in the task (`X-KOMBU-TAG`) would survive room renames but adds a property other apps do not keep, so it was not chosen.

### D2 Reading tags

Two intent filters:

- `android.nfc.action.NDEF_DISCOVERED` with `<data android:scheme="kombu" />` on a small invisible `NfcTagActivity`: Android's tag dispatch starts it for a tag whose first record is a URI record with the scheme `kombu`, also from the lock screen once the phone is unlocked, and it hands only the link on to `MainActivity` and ends. From Android 17, the NFC service dispatches tags of an app that targets a newer SDK than Android 16 only to activities protected by `android:permission="android.permission.DISPATCH_NFC_MESSAGE"`, a permission only the NFC service holds. That protection cannot be on `MainActivity`, which the launcher and other apps start, hence the separate activity (found in the device check on 2026-12-11: without it, the Pixel read the tag and dispatched it nowhere).
- `android.intent.action.VIEW` with the categories `DEFAULT` and `BROWSABLE` and the same scheme on `MainActivity`: the system camera, or any app, opening the link.

`Intent.appLink()` learns both and returns `AppLink.ChoreTag(uid)`, `AppLink.RoomTag(name)` or `AppLink.UnknownTag`. Because the link can come from any app or web page, it only ever ticks off a chore whose UID the sender knows, shows the undo, and never deletes or changes anything else. This is accepted: guessing a UID is not practical, and a completion can always be undone or deleted.

### D3 What a scan does

`SignedInScreens` handles a tag link like the other links from outside (navigation spec): it shows the household area and hands the tag on as a one-shot request.

- Navigation: when `Route.Household` is on the back stack, Kombu closes the screens above it; otherwise it adds `Route.Household` on top, so that back returns to the screen before (for example cooking mode). This never adds a second `Route.Household`.
- Request: an app-wide `HouseholdRequests` holder in the application container (one `MutableStateFlow` of a pending `TagRequest`; one for the whole app, because the household view model outlives a recreated activity) is set by the link handler and taken exactly once by the household view model when it is active; the screen opens the room of a room request. A request taken once is cleared, so a configuration change does not repeat it.

For a chore request, the view model first calls `ChoreRepository.checkScan(listId, uid)`, which stores nothing: it finds the open chore with that UID in the chosen list, checks the newest completion of that UID (by any person) and whether the chore could be ticked off. When it could, the area asks "Mark <name> as done?" with when it is due, and only "Done" calls `ChoreRepository.scan(listId, uid, person)`, which in one transaction checks the same again and ticks off through the existing `tick` (so a completion that arrived while the question was open still counts as just done):

```
checkScan = Ready(chore)                  -> question "Mark <name> as done?" with Done and Cancel
          | JustDone(name, person, at)    -> message "<name> was just done by <person> at <time>"
          | NotInList                     -> message "This tag's chore is not in the chore list"
          | Refused(name, reason)         -> the existing notice for refused edits
scan      = Done(name, tick)              -> TickNotice "<name> done" with undo
          | JustDone | NotInList | Refused, as above
```

The question lives in the view model's state, so it survives a configuration change; a newer scan replaces it, and cancelling only clears it.

`JustDone` applies when the newest completion is less than ten minutes before `now`; the ten minutes are a constant in the repository. A one-off task with the UID counts as not in the list, since tags are only offered for chores. Without a chosen list the area shows its existing offer to choose one and the request is dropped; without an account the login shows and the link is dropped, as for the other links.

### D4 Making tags

The chore sheet of an existing chore (not a one-off task) and the title bar of an open room get an action "Tag". It opens a small sheet with "Write NFC tag" (only when the phone has NFC) and "Show QR code".

Writing uses `NfcAdapter.enableReaderMode` on the activity while the write sheet is open, for NFC-A/B/F/V, with `FLAG_READER_SKIP_NDEF_CHECK` off. Reader mode also keeps Kombu's own dispatch from ticking off a Kombu tag that is held to write it. For each tag found, Kombu writes one NDEF message with one URI record (`NdefRecord.createUri`) through `Ndef` (or `NdefFormatable` for an empty tag), off the main thread, and maps the outcomes: written, read-only, too small, not NDEF, lost. Reader mode ends when the sheet closes. A thin `TagWriter` interface hides `NfcAdapter` so the sheet's states are tested on the JVM with a fake.

The QR code is drawn with ZXing `core` (`QRCodeWriter`, error correction M) into a bitmap with the name below it, and shared as a PNG through a `FileProvider` in the cache with `ACTION_SEND`. Strings come from resources; the name is the user's own chore or room name.

### D5 Dependencies

`com.google.zxing:core` (Apache-2.0), pure Java, used only in `app` to encode. It needs no permission and no Play Services. NFC uses the platform API; the manifest declares `android.permission.NFC` and `<uses-feature android:name="android.hardware.nfc" android:required="false" />`, so phones without NFC can still install Kombu.

## Offline behaviour and failure modes

Nothing in this change talks to the server. A scan ticks off on the device like a tap and syncs later (spec household-chores, "Ticking off a chore"). The ten-minute guard sees only completions the device knows, so two members scanning the same tag on two phones before either syncs both record a completion; that is the existing rule "Two people at once" and is accepted. NFC write failures are reported per tag and leave the sheet waiting; a QR share that no app takes changes nothing.

## Test strategy

- JVM: `ChoreTagLink` (round trip, encoding of spaces, slashes and umlauts, rejects), `ChoreRepository.scan` on Robolectric with an in-memory database (done, just done by self and by another person, after ten minutes, not in list, one-off task, read-only and conflict refusals), `Intent.appLink()` for NDEF and VIEW intents.
- Robolectric UI: the tag sheet with and without NFC and with NFC off, the write states with a fake `TagWriter`, the QR view and its share intent, a chore tag link in each position of the back stack (household on top, a choice screen above it, cooking mode on top, Kombu started by the link), a room tag opening the room, and every message of "Tags that lead nowhere" and "Scans that cannot tick off".
- Device: writing and scanning a real NFC tag on the Pixel, scanning with Kombu closed and with the screen locked, and whether the system camera opens a `kombu://` QR code.
- Coverage: the new code sits in `app` and `data`, whose thresholds stay as they are; the Android-only parts (`NfcAdapter` binding, bitmap drawing) are kept thin behind interfaces so the logic is covered.

## Risks / Trade-offs

- [The Pixel camera does not offer to open a `kombu://` QR code] → checked first on the device (task 1.1, the maintainer's decision of 2026-12-07). If it does not, implementation pauses and the maintainer chooses between keeping QR codes as NFC-only fallback text, dropping QR codes, or a follow-up change that reads QR codes inside Kombu with CameraX and ZXing (camera permission, no Play Services).
  Result of the check on 2026-12-11: a QR scanner app on the Pixel opened the `kombu://chore/test` code in Kombu through the `VIEW` intent filter. The maintainer scans with such an app and does not need the system camera to open the link, so QR codes stay as planned and no in-app scanner is needed.
- [Tags on Android before 17] → the protected activity should receive tags on earlier releases too, if the NFC service holds `DISPATCH_NFC_MESSAGE` there as well. The platform's NFC documentation does not say so; it rests on the report of another app that made the same change, and it could only be checked on the Pixel with Android 17. A report of a phone with an earlier Android that does not open Kombu from a tag would point here.
- [Android 17 does not dispatch tags to a stopped app] → after a force stop, or before Kombu was first opened, a scan does nothing until Kombu is opened once; this is the platform's rule and is accepted.
- [A room tag breaks when the room is renamed] → the scan says so and names the room; the tag is written again. Accepted for now (D1).
- [Any app can send a `kombu://chore/…` link] → only completions, only for known UIDs, always with undo (D2).
- [NFC tags of other kinds or very small tags] → the write reports it; links are short (a UID is typically 36 characters, so about 50 bytes fit common NTAG213 tags with 144 bytes).
- [Two members scan before syncing] → both completions count, as for two taps today.

## Migration Plan

No migration: no stored data changes. Tags written by this version keep working as long as the link form of D1 is read; a later form must keep reading it.
