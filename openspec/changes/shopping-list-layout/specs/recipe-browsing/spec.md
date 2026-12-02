# Spec Delta

## ADDED Requirements

### Requirement: Sync status light
The recipe list SHALL show the state of the sync as a status light in its title bar and SHALL sync when pulled down (spec sync-indicator). The sheet that opens on tap SHALL also show the number of local recipes, and SHALL offer to show the recipes that need attention when there are conflicts or refused uploads. Kombu SHALL show no separate sync status bar above the list.

#### Scenario: Everything synced
- **WHEN** the last sync completed and nothing is pending
- **THEN** the light is green, and the sheet shows the time of that sync, the number of recipes, and no counts

#### Scenario: Offline with pending changes
- **WHEN** the device is offline and two changes are pending
- **THEN** the light is yellow, and the sheet shows that Kombu is offline and that two changes are waiting

#### Scenario: Credentials rejected
- **WHEN** the server rejected the stored credentials
- **THEN** the light is red, and the sheet offers the sign-in

#### Scenario: Two conflicts
- **WHEN** two recipes are in conflict and the user taps the light
- **THEN** the light is red, and the sheet offers to show the two recipes, which opens the list with the attention filter

## MODIFIED Requirements

### Requirement: Attention filter
The list SHALL offer a filter that shows only recipes that need the user: conflicts and refused uploads. The full sync status, opened from the status light, SHALL open the list with this filter when it reports conflicts or refused uploads.

#### Scenario: Two conflicts
- **WHEN** two recipes are in conflict and the user chooses the attention filter
- **THEN** the list shows exactly those two recipes

## REMOVED Requirements

### Requirement: Sync status bar
**Reason**: The bar above the list takes a row of space for information that is rarely needed. The status light in the title bar and pulling the list down replace it (spec sync-indicator).
**Migration**: The same information and actions are in the sheet that the status light opens; "Sync now" is also reached by pulling the list down. See the requirement "Sync status light".
