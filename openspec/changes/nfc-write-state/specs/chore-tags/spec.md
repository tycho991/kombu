## ADDED Requirements

### Requirement: NFC turned on or off while writing
When NFC is turned on or off while the sheet for writing a tag is open, also from the quick settings or while Kombu is in the background, Kombu SHALL show the new state within about a second of being in front and start or stop writing accordingly. Once NFC is back on after Kombu has shown it off, it SHALL ask again to hold a tag to the phone, not show what became of a tag held before.

#### Scenario: NFC turned on while writing
- **WHEN** the sheet for writing the tag of `Wipe the hob` says that NFC is off, and the user turns NFC on in the quick settings
- **THEN** the sheet asks to hold a tag to the phone and writes the link of `Wipe the hob` to the next tag held there

#### Scenario: NFC turned off and on again
- **WHEN** the user has written a tag and turns NFC off and on again while the sheet is open
- **THEN** the sheet first says that NFC is off, then asks to hold a tag to the phone again instead of saying that the tag is written
