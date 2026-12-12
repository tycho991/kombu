# Spec Delta

## ADDED Requirements

### Requirement: Owner and sharing of task lists
For each task list Kombu finds, it SHALL report whether the account owns it, the owner's display name when another account owns it, and for an own list whether it is shared with at least one other account or group. A list without an owner on the server SHALL count as owned.

#### Scenario: Shared list
- **WHEN** the account `sam` with the display name `Sam` shares the list `Einkauf` with the account
- **THEN** Kombu reports `Einkauf` as not owned, with the owner `Sam`

#### Scenario: Own list shared with others
- **WHEN** the account owns the list `Haushalt` and has shared it with a group
- **THEN** Kombu reports `Haushalt` as owned and shared

#### Scenario: Own list not shared
- **WHEN** the account owns the list `Drogerie` and has shared it with nobody
- **THEN** Kombu reports `Drogerie` as owned and not shared

### Requirement: Names of shared task lists
For a task list another account owns, Kombu SHALL report the name without the owner's display name that the server appends in parentheses, and only when it matches that owner exactly. Without an owner display name, it SHALL report the name as the server sends it.

#### Scenario: Suffix of the owner
- **WHEN** the server names the list shared by `Sam` as `Einkauf (Sam)`
- **THEN** Kombu reports the name `Einkauf`

#### Scenario: Other parentheses
- **WHEN** the server names a list shared by `Sam` as `Party (Samstag)`
- **THEN** Kombu reports the name `Party (Samstag)`

#### Scenario: Server without owner names
- **WHEN** the server reports a shared list `Einkauf (Sam)` without an owner display name
- **THEN** Kombu reports the name `Einkauf (Sam)`, the list as not owned, and no owner name
