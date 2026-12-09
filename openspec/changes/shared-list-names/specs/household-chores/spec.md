# Spec Delta

## MODIFIED Requirements

### Requirement: Choosing the chore list
Kombu SHALL offer a screen to choose the chore list among the account's task lists, with name, color, the share symbol for shared lists (spec sharing, "Share symbol") and whether it may only be read, or to create a new one by name. Kombu SHALL use one chore list at a time and store the choice on the device. A list used for shopping SHALL be shown as such and SHALL NOT be offered.

#### Scenario: First open
- **WHEN** no chore list is chosen and the user opens the area "Household"
- **THEN** the area explains the chores and offers to choose or create a chore list

#### Scenario: Choosing a shared list
- **WHEN** the user chooses the list `Haushalt` that another account shares
- **THEN** the area "Household" shows the chores of `Haushalt` after the next sync, and the shopping list does not offer `Haushalt`

#### Scenario: A shopping list is not offered
- **WHEN** the user uses `Einkauf` as a shopping list and opens the chore list choice
- **THEN** `Einkauf` is shown as used for shopping and cannot be chosen

#### Scenario: Choosing offline
- **WHEN** the user opens the screen without network
- **THEN** Kombu says that the account's lists cannot be loaded, offers no new choice, and creates nothing

#### Scenario: Shared lists are marked
- **WHEN** the user opens the chore list choice with the list `Haushalt` shared by another account
- **THEN** `Haushalt` shows the share symbol and no text about sharing
