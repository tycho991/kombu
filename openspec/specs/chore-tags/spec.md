# chore-tags Specification

## Purpose

Lets the household tick off a chore or open a room by scanning an NFC tag or a QR code at the place where the chore happens: Kombu writes the tags and shows the codes, and a scan asks before ticking off, guards against counting a chore twice and says why when a tag leads nowhere.

## Requirements

### Requirement: Links of chores and rooms
The link of a chore SHALL name the chore by the unique id of its task, and the link of a room SHALL name the room by its name. A link SHALL hold nothing else: no server address, no account, no chore list. The same link SHALL serve every member whose chosen chore list holds the chore or the room.

#### Scenario: Link of a chore
- **WHEN** the user makes a tag for the chore `Wipe the hob`
- **THEN** its link holds the unique id of the task `Wipe the hob` and no address of the server or name of the account

#### Scenario: Renamed chore
- **WHEN** the user renames the chore `Wipe the hob` to `Clean the hob` after writing its tag
- **THEN** scanning the tag offers to tick off `Clean the hob`

#### Scenario: Another member scans
- **WHEN** a member whose chosen chore list is shared with the user scans the tag of `Wipe the hob`
- **THEN** Kombu offers that member to tick off `Wipe the hob`, and confirming ticks it off for that member

### Requirement: Making a tag
The user SHALL be able to make a tag for a chore from the chore's sheet and for a room from the room's view. Kombu SHALL offer to write the link to an NFC tag and to show it as a QR code. One-off tasks SHALL NOT offer a tag.

#### Scenario: Chore
- **WHEN** the user opens the sheet of the chore `Wipe the hob` and chooses to make a tag
- **THEN** Kombu offers to write an NFC tag and to show a QR code for `Wipe the hob`

#### Scenario: One-off task
- **WHEN** the user opens the one-off task `Change the lamp`
- **THEN** no tag is offered

### Requirement: Writing an NFC tag
When the user chooses to write an NFC tag, Kombu SHALL ask the user to hold a tag to the phone and SHALL write the link to the next tag held there, replacing what it held, then say that the tag is written. When a tag cannot take the link, for example because it is locked, too small or taken away too soon, Kombu SHALL say so and keep waiting for another tag until the user cancels.

#### Scenario: Written
- **WHEN** the user writes the tag of `Wipe the hob` and holds an empty tag to the phone
- **THEN** Kombu says that the tag is written, and scanning it offers to tick off `Wipe the hob`

#### Scenario: Locked tag
- **WHEN** the user holds a locked tag to the phone
- **THEN** Kombu says that the tag cannot be written and keeps waiting for another tag until the user cancels

### Requirement: Phones without NFC
Without NFC on the phone, Kombu SHALL offer only the QR code. With NFC turned off, it SHALL say so when the user chooses to write a tag and offer to open the system setting.

#### Scenario: Phone without NFC
- **WHEN** the phone has no NFC
- **THEN** making a tag offers only the QR code

#### Scenario: NFC turned off
- **WHEN** NFC is turned off and the user chooses to write a tag
- **THEN** Kombu says that NFC is off and offers to open the system setting

### Requirement: QR code of a tag
Kombu SHALL show the link as a QR code with the name of the chore or room below it, and SHALL offer to share it as an image, for example to print it. The image SHALL show only the code and the name. When the link is too long for a QR code, Kombu SHALL say so instead of the code and offer no image.

#### Scenario: Share for printing
- **WHEN** the user shows the QR code of the room `Kitchen` and shares it
- **THEN** the share sheet offers an image with the code and the name `Kitchen`

#### Scenario: Link too long for a code
- **WHEN** the user shows the QR code of a room whose name makes the link too long for a QR code
- **THEN** Kombu says that the tag's link is too long for a QR code, and offers nothing to share

### Requirement: Scanning a chore's tag
Scanning the tag of a chore SHALL show the household area and ask whether to tick the chore off, naming the chore and when it is due. Confirming SHALL tick the chore off for the signed-in person as ticking it off by hand does, also when it is not due yet, and without network, and SHALL show the message "<chore> done" with the usual undo. Cancelling SHALL record nothing.

#### Scenario: Due chore
- **WHEN** the user scans the tag of the weekly chore `Clean the sink`, which is due, on 5 May
- **THEN** Kombu asks whether to mark `Clean the sink` as done and says that it is due today

#### Scenario: Confirmed
- **WHEN** Kombu asks about `Clean the sink` after a scan on 5 May and the user confirms
- **THEN** a completion by the user is recorded, `Clean the sink` is due on 12 May, and the household area shows "Clean the sink done" with undo

#### Scenario: Cancelled
- **WHEN** Kombu asks about `Clean the sink` after a scan and the user cancels
- **THEN** nothing is recorded and the household area stays as it was

#### Scenario: Not due yet
- **WHEN** the user scans the tag of `Clean the sink` two days after it was last done and confirms
- **THEN** a completion is recorded, and the chore is due one interval from today

#### Scenario: Undo after a scan
- **WHEN** the user scans the tag of `Clean the sink`, confirms and taps undo
- **THEN** the completion is removed and the earlier due date is back

#### Scenario: Scanned from the chore list choice
- **WHEN** the household area is open with the chore list choice above it, and the user scans the tag of `Clean the sink`
- **THEN** the choice closes and the household area asks about `Clean the sink`

#### Scenario: Scanned while Kombu is closed
- **WHEN** Kombu is not running and the user scans the tag of `Clean the sink`
- **THEN** Kombu starts and the household area asks about `Clean the sink`

### Requirement: Where a scan shows the household area
To show the household area for a scanned tag, Kombu SHALL keep the household area when it is on top. Otherwise it SHALL open a household area above the current screen, so that back returns there, also when another household area lies further down. A scan SHALL close no screen, so that no unsaved work is lost. A household area opened above other screens SHALL offer no area bar, since switching areas would close the screens below.

#### Scenario: Household area below
- **WHEN** the settings are open above the household area and the user scans the tag of `Clean the sink`
- **THEN** a household area opens above the settings and asks about `Clean the sink`, back returns to the settings, and back again to the household area below them

#### Scenario: Editor with unsaved changes above the household area
- **WHEN** a shared recipe card opened the recipe editor above the household area, the user changed its name and scans the tag of the room `Kitchen`
- **THEN** a household area opens above the editor with `Kitchen` open, and back returns to the editor with the changed name

#### Scenario: No area bar above other screens
- **WHEN** the recipe list is open and the user scans the tag of the room `Kitchen`
- **THEN** a household area opens above the recipe list without the area bar, and back returns to the recipe list with its area bar

### Requirement: A chore just done is not done twice
When the newest completion of a chore that Kombu knows is less than ten minutes old, scanning its tag SHALL NOT ask, SHALL record nothing and SHALL say that the chore was just done, by whom and when.

#### Scenario: Scanned twice
- **WHEN** the user scans the tag of `Clean the sink`, confirms, and scans it again five minutes later
- **THEN** the second scan asks nothing, records nothing and Kombu says that `Clean the sink` was just done by the user

#### Scenario: Done by someone else a moment ago
- **WHEN** Sam ticked off `Clean the sink` three minutes ago, the user's Kombu has synced it, and the user scans the tag
- **THEN** Kombu asks nothing, records nothing and says that Sam just did `Clean the sink`

#### Scenario: After ten minutes
- **WHEN** the user scans the tag of `Clean the sink` eleven minutes after its last completion
- **THEN** Kombu asks about `Clean the sink`, and confirming records a new completion

### Requirement: Scanning a room's tag
Scanning the tag of a room SHALL show the household area with that room open, its due chores first as always. It SHALL tick nothing off. The rename dialog of another room SHALL close.

#### Scenario: Room
- **WHEN** the user scans the tag of the room `Kitchen`
- **THEN** the household area shows the chores of `Kitchen`, and no completion is recorded

#### Scenario: Room tag while another room is being renamed
- **WHEN** the rename dialog of the room `Bath` is open and the user scans the tag of the room `Kitchen`
- **THEN** the rename dialog closes, `Kitchen` is open, and no room is renamed

### Requirement: Tags that lead nowhere
When a scanned tag names a chore or a room that the chosen chore list does not hold, Kombu SHALL ask nothing, record nothing and SHALL say that the tag's chore or room is not in the chore list, so that the tag may need writing again. A link of the Kombu form that Kombu cannot read SHALL be reported as an unknown tag.

#### Scenario: Deleted chore
- **WHEN** the user deleted `Wipe the hob` and scans its tag
- **THEN** nothing is recorded and Kombu says that the tag's chore is not in the chore list

#### Scenario: Renamed room
- **WHEN** the user renamed the room `Bath` to `Bathroom` and scans the tag of `Bath`
- **THEN** Kombu says that the room `Bath` is not in the chore list

### Requirement: Scans that cannot tick off
A scan SHALL record nothing when no chore list is chosen, and then show the household area with its offer to choose one; without a signed-in account, Kombu SHALL show the login. A chore that cannot be ticked off, because the list can only be read or the chore is in conflict, SHALL be pointed out as for any refused chore edit (spec household-chores), without asking first.

#### Scenario: No chore list
- **WHEN** the user has not chosen a chore list and scans the tag of `Wipe the hob`
- **THEN** nothing is recorded and Kombu shows the household area, which offers to choose a chore list

#### Scenario: Read-only chore list
- **WHEN** the chosen chore list is shared read-only with the user and the user scans the tag of `Wipe the hob`
- **THEN** nothing is recorded, and the household area shows the notice for refused chore edits that names `Wipe the hob` and says that the list can only be read

### Requirement: NFC turned on or off while writing
When NFC is turned on or off while the sheet for writing a tag is open, also from the quick settings or while Kombu is in the background, Kombu SHALL show the new state within about a second of being in front and start or stop writing accordingly. Once NFC is back on after Kombu has shown it off, it SHALL ask again to hold a tag to the phone, not show what became of a tag held before.

#### Scenario: NFC turned on while writing
- **WHEN** the sheet for writing the tag of `Wipe the hob` says that NFC is off, and the user turns NFC on in the quick settings
- **THEN** the sheet asks to hold a tag to the phone and writes the link of `Wipe the hob` to the next tag held there

#### Scenario: NFC turned off and on again
- **WHEN** the user has written a tag and turns NFC off and on again while the sheet is open
- **THEN** the sheet first says that NFC is off, then asks to hold a tag to the phone again instead of saying that the tag is written
