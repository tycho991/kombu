# Spec Delta

## MODIFIED Requirements

### Requirement: Where the motif moves
Kombu SHALL show the moving motif above the form of the login screen, above the text of an empty shopping list that the user may change, and at the top of the "App" section of the settings screen. It SHALL NOT show it on any other screen, nor on an empty list that can only be read. It SHALL move only while it is visible.

#### Scenario: Empty shopping list
- **WHEN** the user opens a shopping list with no open and no done items
- **THEN** the moving motif is shown above the text that the list is empty

#### Scenario: First item added
- **WHEN** the user adds the first item to that list
- **THEN** the motif is gone and the item is shown

#### Scenario: Read-only empty list
- **WHEN** the user opens an empty list shared read-only
- **THEN** the list shows its text without the motif

#### Scenario: Login
- **WHEN** the user opens Kombu for the first time
- **THEN** the login screen shows the moving motif above the server address field
