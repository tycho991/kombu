# Spec Delta

## ADDED Requirements

### Requirement: Owner and sharing of calendars
For each calendar for events Kombu finds, it SHALL report the owner's display name when another account owns it, and for an own calendar whether it is shared with at least one other account or group.

#### Scenario: Shared calendar
- **WHEN** the account `sam` with the display name `Sam` shares the calendar `Essensplan` with the account
- **THEN** Kombu reports `Essensplan` as not owned, with the owner `Sam`

#### Scenario: Own calendar shared with others
- **WHEN** the account owns the calendar `Essensplan` and has shared it with another account
- **THEN** Kombu reports `Essensplan` as owned and shared

### Requirement: Names of shared calendars
For a calendar another account owns, Kombu SHALL report the name without the owner's display name that the server appends in parentheses, and only when it matches that owner exactly. Without an owner display name, it SHALL report the name as the server sends it.

#### Scenario: Suffix of the owner
- **WHEN** the server names the calendar shared by `Sam` as `Essensplan (Sam)`
- **THEN** Kombu reports the name `Essensplan`

#### Scenario: Other parentheses
- **WHEN** the server names a calendar shared by `Sam` as `Grillen (Samstag)`
- **THEN** Kombu reports the name `Grillen (Samstag)`
