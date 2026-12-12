# Spec Delta

## ADDED Requirements

### Requirement: Sharing a list from Kombu
The screens to manage shopping lists, to choose the chore list and to choose the plan calendar SHALL offer "Share" for every list or calendar the account owns and may change. They SHALL NOT offer it for one another account owns, nor for a read-only one such as Nextcloud's contact birthdays calendar. "Share" SHALL open the share screen of that list or calendar.

#### Scenario: Own shopping list
- **WHEN** the user opens "Manage lists" and the account owns the list `Einkauf`
- **THEN** `Einkauf` offers "Share", which opens the share screen of `Einkauf`

#### Scenario: Plan calendar
- **WHEN** the user opens the plan calendar choice and the account owns the calendar `Essensplan`
- **THEN** `Essensplan` offers "Share"

#### Scenario: List of another account
- **WHEN** the user opens the chore list choice and the list `Haushalt` is shared by another account
- **THEN** `Haushalt` does not offer "Share"

#### Scenario: Read-only calendar
- **WHEN** the user opens the plan calendar choice and the account owns the read-only calendar `Geburtstage`
- **THEN** `Geburtstage` does not offer "Share"

### Requirement: Finding people to share with
The share screen SHALL let the user search the Nextcloud users and groups by name and SHALL show each match with its display name and whether it is a group. Users and groups the list is already shared with SHALL NOT be offered again.

#### Scenario: Searching
- **WHEN** the user types `ale` on the share screen of `Einkauf`
- **THEN** Kombu shows the matching users and groups, groups marked as groups

#### Scenario: Already shared
- **WHEN** `Einkauf` is already shared with `Alex` and the user searches for `ale`
- **THEN** `Alex` is not offered

### Requirement: Shares from Kombu allow editing
When the user chooses a user or group on the share screen, Kombu SHALL share the list or calendar with them for reading and writing. After the share succeeded, the share screen SHALL list them, and the list SHALL show the share symbol (spec sharing, "Share symbol").

#### Scenario: Sharing with a user
- **WHEN** the user chooses `Alex` on the share screen of `Einkauf`
- **THEN** `Einkauf` is shared with `Alex` for editing, `Alex` appears in the list of shares, and `Einkauf` shows the share symbol

#### Scenario: Sharing with a group
- **WHEN** the user chooses the group `Familie`
- **THEN** every member of `Familie` can read and write `Einkauf`

### Requirement: Who a list is shared with
The share screen SHALL list the users and groups the list or calendar is shared with, including shares made outside Kombu, and SHALL mark those that may only read. It SHALL NOT offer to change or remove a share and SHALL say that this is done in Nextcloud.

#### Scenario: Shares made elsewhere
- **WHEN** `Einkauf` was shared in Nextcloud with `Alex` for editing and with `Kim` read-only, and the user opens its share screen
- **THEN** the screen lists `Alex` and `Kim`, `Kim` marked as read-only, and says that shares are changed or removed in Nextcloud

### Requirement: Sharing a new list
After the user created a shopping list, a chore list or a plan calendar in Kombu, Kombu SHALL offer to share it now. Choosing it SHALL open the share screen of the new list; skipping it SHALL leave the list unshared.

#### Scenario: Sharing right away
- **WHEN** the user creates the list `Drogerie` and chooses to share it now
- **THEN** the share screen of `Drogerie` opens

#### Scenario: Skipping
- **WHEN** the user creates the chore list `Haushalt` and skips sharing
- **THEN** `Haushalt` is used as the chore list and is shared with nobody

### Requirement: Sharing needs network
Without network, the share screen SHALL say that sharing needs a connection and SHALL offer neither search nor sharing. When a share fails, Kombu SHALL say so and SHALL NOT show the user or group as shared.

#### Scenario: Offline
- **WHEN** the user opens the share screen without network
- **THEN** Kombu says that sharing needs a connection and offers no search

#### Scenario: Failed share
- **WHEN** the user chooses `Alex` and the server refuses the share
- **THEN** Kombu says that the list could not be shared, and `Alex` is not listed as shared
