# Spec Delta

## Purpose

Lets the household see which of its lists and calendars are shared between accounts, and under the names the household gave them, without the owner's name that Nextcloud adds for invited accounts.

## ADDED Requirements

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
