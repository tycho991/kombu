# Spec Delta

## MODIFIED Requirements

### Requirement: Areas of the app
When the user is signed in, Kombu SHALL show a navigation bar with the areas "Recipes", "Plan" and "Shopping". Kombu SHALL open the area the user used last, and the recipes on the first start. Screens inside an area, such as a recipe, the editor or the cooking mode, SHALL hide the bar.

#### Scenario: Back to the shopping list
- **WHEN** the user last used the shopping list and starts Kombu again
- **THEN** Kombu opens on the shopping list

#### Scenario: Back to the plan
- **WHEN** the user last used the plan and starts Kombu again
- **THEN** Kombu opens on the plan

#### Scenario: Cooking without the bar
- **WHEN** the user opens a recipe and starts the cooking mode
- **THEN** the navigation bar is not shown until the user returns to the recipe list
