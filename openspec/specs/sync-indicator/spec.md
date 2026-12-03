# sync-indicator Specification

## Purpose

Shows the state of the sync with Nextcloud in a small, unobtrusive way, as a status light in the title bar of the recipe list and the shopping list, with the full status one tap away and a pull gesture to sync now.

## Requirements

### Requirement: Status light
The title bar of a list with a status light SHALL show it in one of three states. Green with a check mark when the last sync succeeded and nothing is pending. Yellow with an upward arrow when changes are pending or the server cannot be reached. Red with an exclamation mark when there is a conflict, a refused change, another sync failure, or the server rejected the credentials. Red SHALL win over yellow. Screen readers SHALL announce the state.

#### Scenario: All synced
- **WHEN** the last sync succeeded and no change is pending
- **THEN** the light is green with a check mark

#### Scenario: Changes waiting
- **WHEN** two changes are not yet uploaded and the last sync succeeded
- **THEN** the light is yellow with an upward arrow

#### Scenario: Offline
- **WHEN** the last sync failed because the server cannot be reached and nothing is pending
- **THEN** the light is yellow

#### Scenario: Conflict while offline
- **WHEN** an item is in conflict and the server cannot be reached
- **THEN** the light is red with an exclamation mark

#### Scenario: Sign in again
- **WHEN** the server rejected the stored credentials
- **THEN** the light is red, and a screen reader announces that the user must sign in again

### Requirement: Sync in progress
While a sync runs, the status light SHALL show turning arrows in the color of its state before the sync, and SHALL show its new state when the sync ends.

#### Scenario: Running
- **WHEN** a sync starts while the light is yellow
- **THEN** the light shows turning arrows on yellow until the sync ends, and is green afterwards if nothing is left pending

### Requirement: Full status on tap
Tapping the status light SHALL open a sheet with the full status: the time of the last successful sync, the current problem in the app language, the number of pending changes and conflicts, and whether a sync is running. It SHALL offer to sync now and, when the server rejected the credentials, to sign in again instead.

#### Scenario: Offline with pending changes
- **WHEN** the server cannot be reached, three changes are pending, and the user taps the light
- **THEN** the sheet says that the server cannot be reached, that three changes are not uploaded yet, shows the time of the last successful sync, and offers to sync now

#### Scenario: Credentials rejected
- **WHEN** the server rejected the credentials and the user taps the light
- **THEN** the sheet explains it and offers to sign in again

### Requirement: Pull to sync
Pulling the list down from its top SHALL start a sync, also for a read-only list, and show that it runs until it ends. A sync that fails SHALL leave the list as it is and change the status light to the failure's state.

#### Scenario: Pulling in the supermarket
- **WHEN** the user pulls the shopping list down while the network is available
- **THEN** a sync runs, changes of other members appear, and the indicator disappears when the sync ends

#### Scenario: Pulling without network
- **WHEN** the user pulls the list down without network
- **THEN** the list stays as it is and the status light turns yellow
