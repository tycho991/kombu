# Spec Delta

## MODIFIED Requirements

### Requirement: Same input bar in every area
The recipe list, the plan, the shopping list and the household area SHALL show their bottom input field with the same look: a filled, fully rounded field without an underline, a symbol at its start, a hint while it is empty, and its actions at its end, with the same height and the same space around it in every area. Each area SHALL keep its own symbol, hint and actions. The suggestions of a field SHALL be shown as a list directly above it in every area.

#### Scenario: Same look in all areas
- **WHEN** the user opens the recipe list, the plan, a shopping list they may change and a chore list they may change, one after the other
- **THEN** each shows its bottom field with the same shape, height and space around it, directly above the navigation bar

#### Scenario: Own symbol and hint per area
- **WHEN** the fields are empty
- **THEN** the shopping field shows the add symbol and the hint to add an item, the recipe field shows the search symbol and the hint to search recipes, the plan field shows the hint to plan a recipe, and the household field shows the add symbol and the hint to add a chore

#### Scenario: The recipe search keeps its clear button
- **WHEN** the user has typed `lin` into the recipe field
- **THEN** the field shows a button that clears the search, at its end
