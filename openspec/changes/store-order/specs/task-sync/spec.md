## ADDED Requirements

### Requirement: Learned store orders merge by adding
When the learned order of a store link (`X-KOMBU-STORE-AISLE`) was changed differently on the device and on the server, the merge SHALL take for each category the server's visits and sum plus what the device added since the last sync, instead of marking a conflict. A category the device dropped since the last sync, as after renaming or removing it, SHALL be dropped from the server's lines too. Values that Kombu cannot read SHALL be kept from the server. Other properties SHALL merge as before.

#### Scenario: Two phones in the same store
- **GIVEN** the last synced link has `X-KOMBU-STORE-AISLE:2 5 Kühlregal`
- **WHEN** the user's phone adds a visit at place 1 offline, while another member's phone added a visit at place 3 and uploaded `3 8 Kühlregal`
- **THEN** the next sync uploads `X-KOMBU-STORE-AISLE:4 9 Kühlregal` and reports no conflict

#### Scenario: Different categories
- **GIVEN** the last synced link has no learned order
- **WHEN** the user's phone adds `Kühlregal` at place 0 while another member's phone uploaded `Tiefkühl` at place 0
- **THEN** after the next sync the link holds both categories, each with one visit, and no conflict is reported

#### Scenario: Renamed here, learned elsewhere
- **GIVEN** the last synced link has `X-KOMBU-STORE-AISLE:2 5 Kühlregal`
- **WHEN** the user renames `Kühlregal` to `Molkerei` offline, while another member's phone uploaded `3 8 Kühlregal`
- **THEN** the next sync uploads `X-KOMBU-STORE-AISLE:2 5 Molkerei` without a line for `Kühlregal`, and reports no conflict

#### Scenario: Name changed on both sides
- **WHEN** the order of a link changed on both sides and its `LOCATION` was changed differently on both sides
- **THEN** the merge reports a collision, and the link is decided as in "Store link conflicts are decided without asking"

### Requirement: Store link conflicts are decided without asking
Because no screen shows store links, the sync SHALL NOT keep a store link as a conflict. A link changed on the device and deleted on the server SHALL be removed on the device. A link deleted on the device and changed on the server SHALL be deleted on the server. A link whose changes collide SHALL keep the server's version. A server version that is no longer a link of the same store SHALL be kept as it is.

#### Scenario: Learned here, removed elsewhere
- **WHEN** the user's phone learned on a link offline while another member removed the store from the list
- **THEN** after the next sync the link is gone on both and no conflict is reported

#### Scenario: Removed here, learned elsewhere
- **WHEN** the user removed the store from the list offline while another member's phone learned on its link
- **THEN** the next sync deletes the link on the server and reports no conflict

#### Scenario: Turned into an item elsewhere
- **WHEN** another app removed the link marker of a link on the server while the user removed the store from the list offline
- **THEN** after the next sync the other app's version is kept as an item and no conflict is reported

#### Scenario: Changed differently on both sides
- **WHEN** another app changed the `LOCATION` of a link on the server while the user's phone changed it differently and learned on it
- **THEN** after the next sync the phone has the server's version and no conflict is reported
