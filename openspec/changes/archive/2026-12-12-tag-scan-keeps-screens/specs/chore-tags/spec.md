## MODIFIED Requirements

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

### Requirement: Scanning a room's tag
Scanning the tag of a room SHALL show the household area with that room open, its due chores first as always. It SHALL tick nothing off. The rename dialog of another room SHALL close.

#### Scenario: Room
- **WHEN** the user scans the tag of the room `Kitchen`
- **THEN** the household area shows the chores of `Kitchen`, and no completion is recorded

#### Scenario: Room tag while another room is being renamed
- **WHEN** the rename dialog of the room `Bath` is open and the user scans the tag of the room `Kitchen`
- **THEN** the rename dialog closes, `Kitchen` is open, and no room is renamed

### Requirement: QR code of a tag
Kombu SHALL show the link as a QR code with the name of the chore or room below it, and SHALL offer to share it as an image, for example to print it. The image SHALL show only the code and the name. When the link is too long for a QR code, Kombu SHALL say so instead of the code and offer no image.

#### Scenario: Share for printing
- **WHEN** the user shows the QR code of the room `Kitchen` and shares it
- **THEN** the share sheet offers an image with the code and the name `Kitchen`

#### Scenario: Link too long for a code
- **WHEN** the user shows the QR code of a room whose name makes the link too long for a QR code
- **THEN** Kombu says that the tag's link is too long for a QR code, and offers nothing to share
