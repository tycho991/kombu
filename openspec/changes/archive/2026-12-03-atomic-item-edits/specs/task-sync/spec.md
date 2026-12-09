# Spec Delta

## ADDED Requirements

### Requirement: Several properties change in one step
A change to several properties of a task at once SHALL be stored on the device in one step, as one pending change, so that a sync uploads either all of them or none.

#### Scenario: Several properties in one step
- **WHEN** a sync is uploading while the user renames `Milch` to `Hafermilch` and changes its category in one edit
- **THEN** the sync uploads either the old task or the task with both changes, never only the new name
