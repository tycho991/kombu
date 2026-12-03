# Spec Delta

## MODIFIED Requirements

### Requirement: Editing and deleting items
Tapping an item SHALL open its details, where the user can rename it, set or clear its category and its quantity, and delete it. For the category, Kombu SHALL offer the categories used in the list and accept a new one. Saving the details SHALL store the name, the category and the quantity together: either all of the changes are stored or none of them, and a sync SHALL never upload the item with only part of them. Deleting SHALL ask for no confirmation but offer to undo for a few seconds.

#### Scenario: Giving a category
- **WHEN** the user opens `Batterien` and chooses the new category `Drogerie`
- **THEN** `Batterien` moves into the group `Drogerie`

#### Scenario: Deleting with undo
- **WHEN** the user deletes `Brot` and taps "Undo" right away
- **THEN** `Brot` is in the list again and nothing is deleted on the server

#### Scenario: Name, category and quantity at once
- **WHEN** the user opens `Milch`, renames it to `Hafermilch`, clears its category and sets the quantity `2`
- **THEN** `Hafermilch` with the quantity 2 and without a category is stored as one change, and the next sync uploads all three changes together

## ADDED Requirements

### Requirement: Refused edits are pointed out
When Kombu cannot store an edit from the shopping list because the item is in conflict, the list can now only be read, the list is gone from the account, or the item no longer exists, the shopping list SHALL show a short notice that names the item and the reason. Nothing of the refused edit SHALL be stored, and the list SHALL show the item as it is stored. Deleting an item that no longer exists SHALL count as done, without a notice.

#### Scenario: Conflict while editing
- **WHEN** the user has the details of `Milch` open, a sync turns `Milch` into a conflict, and the user saves a new name
- **THEN** a notice says that `Milch` was not saved because it has a conflict, the item keeps its name, and nothing is uploaded for this edit

#### Scenario: List became read-only
- **WHEN** a sync finds that the open list can now only be read, just before the user ticks off `Brot`
- **THEN** a notice says that the change was not saved because the list can only be read, and `Brot` stays open

#### Scenario: Item deleted elsewhere
- **WHEN** another member deletes `Eier`, a sync removes it, and then the user's undo time for deleting `Eier` ends
- **THEN** no notice of a refused edit is shown for an item that is gone in both places

#### Scenario: Item gone while its details are open
- **WHEN** a sync removes `Käse`, deleted by another member, while the user has its details open, and the user then saves a new quantity
- **THEN** a notice says that `Käse` was not saved because it no longer exists

### Requirement: Every shopping edit can be refused
The notice for a refused edit SHALL appear for saving the details, ticking off, opening again, deleting once the undo time is over, adding an item, reusing an item bought before, and adding a quantity to an item already on the list.

#### Scenario: Adding to a list that became read-only
- **WHEN** a sync finds that the open list can now only be read, just as the user adds `Butter`
- **THEN** a notice says that `Butter` was not saved because the list can only be read, and `Butter` is not on the list
