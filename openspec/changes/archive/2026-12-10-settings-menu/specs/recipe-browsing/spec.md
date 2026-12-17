# Spec Delta

## MODIFIED Requirements

### Requirement: Sort order
The list SHALL be sorted by name in the alphabetical order of the app language by default. The user SHALL be able to sort by last change instead, newest first, chosen in the overflow menu of the recipe list. Kombu SHALL keep the chosen order when the app is restarted.

#### Scenario: Default order
- **WHEN** the user opens the list for the first time
- **THEN** recipes are sorted by name, and `Äpfel im Schlafrock` sorts with the `A` names in German

#### Scenario: Last change
- **WHEN** the user sorts by last change
- **THEN** the recipe changed most recently, here or on the server, comes first

#### Scenario: Sorting from the menu
- **WHEN** the user opens the overflow menu of the recipe list
- **THEN** it offers both orders with the chosen one marked, above "Settings"
