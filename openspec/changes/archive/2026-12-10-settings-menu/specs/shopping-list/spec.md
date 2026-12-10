# Spec Delta

## MODIFIED Requirements

### Requirement: Switching lists
The title of the shopping list SHALL name the open list and open a menu with every list chosen for shopping. The overflow menu of the shopping area SHALL offer "Manage lists". Kombu SHALL remember the list opened last. Without a list chosen for shopping, the shopping list SHALL say so and offer to choose or create one.

#### Scenario: Two lists
- **WHEN** the user has chosen `Einkauf` and `Drogerie`, opens `Drogerie` and starts Kombu again
- **THEN** the shopping list shows `Drogerie`, and the title menu offers `Einkauf`

#### Scenario: Managing from the overflow menu
- **WHEN** the user opens the overflow menu of the shopping area
- **THEN** it offers "Manage lists" above "Settings", and the title menu offers only the chosen lists

#### Scenario: No list yet
- **WHEN** the user opens the shopping list before choosing any list
- **THEN** Kombu explains that no list is chosen and offers "Manage lists"

#### Scenario: Only the chore list
- **WHEN** the only list Kombu uses is the chore list
- **THEN** the shopping list explains that no list is chosen and offers "Manage lists"
