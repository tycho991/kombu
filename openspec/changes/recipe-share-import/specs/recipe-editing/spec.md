# Spec Delta

## MODIFIED Requirements

### Requirement: Create a recipe
The recipe list SHALL offer to create a recipe. It SHALL open the editor with empty fields. A recipe shared from another app SHALL open the same editor with the fields filled in from the shared text. Saving SHALL store the recipe on the device at once, show it in the list and mark it as not uploaded yet.

#### Scenario: New recipe offline
- **WHEN** the user creates a recipe named `Linsensuppe` without network and saves it
- **THEN** `Linsensuppe` appears in the list with the "not uploaded yet" marker

#### Scenario: Uploaded by the next sync
- **WHEN** a sync runs after the user saved a new recipe
- **THEN** the recipe exists on the server and its marker is gone

#### Scenario: Cancelled before saving
- **WHEN** the user opens the editor for a new recipe and leaves it without entering anything
- **THEN** no recipe is created

#### Scenario: Imported recipe saved
- **WHEN** the user shares a recipe card, checks the filled-in editor and saves
- **THEN** the recipe appears in the list with the "not uploaded yet" marker, with the fields from the card

#### Scenario: Imported recipe discarded
- **WHEN** the user shares a recipe card and leaves the editor, confirming that the changes are discarded
- **THEN** no recipe is created
