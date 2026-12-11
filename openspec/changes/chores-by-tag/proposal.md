# Proposal

## Why

Chores happen away from the phone: at the washing machine, by the plants, at the bin. Opening Kombu, finding the room and the chore, and ticking it off afterwards is easy to forget, and a forgotten tick makes the household's urgency and fairness numbers wrong. A tag at the place of the chore lets whoever did it record it with one scan.

## What Changes

- Kombu links a chore or a room to an NFC tag or a QR code. Both carry the same Kombu link, which names the chore by its unique id or the room by its name, and nothing about the server or the account.
- Scanning a chore's tag asks whether to tick the chore off, naming it and when it is due; confirming ticks it off for the signed-in person, also when it is not due yet, and shows the household area with "<chore> done" and the usual undo.
- A second scan of the same chore within ten minutes of its last completion records nothing and says that it was just done.
- Scanning a room's tag opens that room in the household area, due chores first; the user ticks off by hand.
- Kombu writes NFC tags itself and shows a QR code for a chore or a room, which the user can share, for example to print it.
- A tag whose chore or room no longer exists, or that is scanned on a phone without that chore list, ticks nothing and says why.
- One tag serves the whole household: any member whose chosen chore list holds the chore can scan it.
- Out of scope: scanning QR codes inside Kombu (the system camera opens the link), tags for one-off tasks, tags for shopping lists or recipes, reading or erasing tags of other apps, a list of written tags.

## Capabilities

### New Capabilities
- `chore-tags`: links for chores and rooms, writing them to NFC tags and showing them as QR codes, and what a scan does.

### Modified Capabilities
- `navigation`: the requirements on links from outside the app name a scanned tag as such a link: it is not held back and never opens a screen twice.

## Impact

- `app`: the link form and its reader (`AppLink`), intent filters for NFC (`NDEF_DISCOVERED`) and for viewing the link, writing NFC tags with Android's own `NfcAdapter`, a QR code view with sharing, actions in the chore sheet and the room view, the household area showing a room and a message on request; strings in en + de.
- `data`: finding a chore of the chosen chore list by its unique id and its newest completion.
- New dependency: ZXing `core` (Apache-2.0, compatible with GPL-3.0-or-later; pure Java, no Google Play Services) only to draw QR codes. No scanner library: reading uses the NFC stack of Android and the system camera app.
- Relies on the fixed decisions of no own backend (the link holds no server address) and no Google Play Services (ML Kit is not used), on R3 (a scan is a completion like a tick, so urgency stays needs-based), R4 (no server URLs or account names in tags), R5 and R6.
- Builds on `household-chores` (ticking off, completions, undo, the person who did a chore) without changing its requirements.
