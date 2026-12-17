# sharing Specification

## Purpose

Lets the household see which of its lists and calendars are shared between accounts, and under the names the household gave them, without the owner's name that Nextcloud adds for invited accounts, and lets the owner share them from Kombu.

## Requirements

### Requirement: Names of shared lists
For a task list or calendar that another account shares with the user, Kombu SHALL show its name without the owner's display name that Nextcloud appends in parentheses. If the name does not end with exactly that owner's name in parentheses, Kombu SHALL show it unchanged.

#### Scenario: Shared shopping list
- **WHEN** the account `sam` with the display name `Sam` shares the list `Einkauf` and the server reports it to the invited account as `Einkauf (Sam)`
- **THEN** Kombu shows `Einkauf` in the title, the title menu and the screen to manage lists

#### Scenario: Shared plan calendar
- **WHEN** the plan calendar `Essensplan` is shared by `Sam` and reported as `Essensplan (Sam)`
- **THEN** the area "Plan" and the screen to choose the plan calendar show `Essensplan`

#### Scenario: Parentheses that are not the owner
- **WHEN** a list shared by `Sam` is reported as `Party (Samstag)`
- **THEN** Kombu shows `Party (Samstag)`

#### Scenario: Own list
- **WHEN** the user's own list is named `Getränke (Keller)`
- **THEN** Kombu shows `Getränke (Keller)`

### Requirement: Share symbol
Kombu SHALL mark a list or calendar with a share symbol when another account shares it with the user, or when the user owns it and has shared it with at least one other account or group. It SHALL show the symbol next to the name in the choice screens for shopping lists, the chore list and the plan calendar, in the title and title menu of the shopping list, and in the titles of the plan and household areas.

#### Scenario: Shared with the user
- **WHEN** the list `Einkauf` is shared by `Sam`
- **THEN** the title of the shopping list and its title menu show `Einkauf` with the share symbol

#### Scenario: Shared by the user
- **WHEN** the user owns the chore list `Haushalt` and has shared it with another account
- **THEN** the area "Household" and the screen to choose the chore list show the share symbol next to `Haushalt`

#### Scenario: Not shared
- **WHEN** the user owns the list `Drogerie` and has not shared it
- **THEN** `Drogerie` is shown without the share symbol

#### Scenario: Offline
- **WHEN** the device has no network and the user opens a list that was shared at the last sync
- **THEN** the share symbol is shown as at the last sync

#### Scenario: Sharing ended
- **WHEN** the user's last share of the list `Drogerie` is removed in Nextcloud
- **THEN** after the next sync `Drogerie` is shown without the share symbol

### Requirement: The share symbol is announced
Screen readers SHALL announce the share symbol as "Shared by" followed by the owner's display name when another account shares the list, and as "Shared by you" when the user shares it. When the owner's display name is unknown, they SHALL announce "Shared by another account".

#### Scenario: Shared by another account
- **WHEN** a screen reader reaches the share symbol of `Einkauf` shared by `Sam`
- **THEN** it announces `Shared by Sam`, in German `Geteilt von Sam`

#### Scenario: Shared by the user
- **WHEN** a screen reader reaches the share symbol of a list the user shares
- **THEN** it announces `Shared by you`, in German `Von dir geteilt`

#### Scenario: Owner unknown
- **WHEN** the server reports no display name for the owner of a shared list
- **THEN** the symbol is announced as `Shared by another account`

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
