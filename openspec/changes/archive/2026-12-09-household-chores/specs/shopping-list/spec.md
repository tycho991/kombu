# Spec Delta

## MODIFIED Requirements

### Requirement: Areas of the app
When the user is signed in, Kombu SHALL show a navigation bar with the areas "Recipes", "Plan", "Shopping" and "Household". The bar SHALL be a short bar, at most 64 dp high, not counting the system navigation area below it. Each area SHALL show its symbol with its name below it, and the open area SHALL be marked. Kombu SHALL open the area the user used last, and the recipes on the first start. Screens inside an area, such as a recipe, the editor or the cooking mode, SHALL hide the bar.

#### Scenario: Back to the shopping list
- **WHEN** the user last used the shopping list and starts Kombu again
- **THEN** Kombu opens on the shopping list

#### Scenario: Back to the plan
- **WHEN** the user last used the plan and starts Kombu again
- **THEN** Kombu opens on the plan

#### Scenario: Back to the household
- **WHEN** the user last used the area "Household" and starts Kombu again
- **THEN** Kombu opens on the household area

#### Scenario: Cooking without the bar
- **WHEN** the user opens a recipe and starts the cooking mode
- **THEN** the navigation bar is not shown until the user returns to the recipe list

#### Scenario: A short bar
- **WHEN** the shopping list is open
- **THEN** the navigation bar is at most 64 dp high, shows "Recipes", "Plan", "Shopping" and "Household" each with its symbol and name, and marks "Shopping"

### Requirement: Managing lists
Kombu SHALL offer a screen to manage the lists it uses for shopping. It SHALL show the account's task lists from the server with their name and color, whether they are shared by another account, and whether the account may only read them. The user SHALL be able to choose a list, to create a new one by name, and to stop using a chosen list. Without network, the screen SHALL say that the lists cannot be loaded, and SHALL still show the chosen lists and let the user stop using them.

#### Scenario: Choosing a shared list
- **WHEN** the user opens "Manage lists" and chooses the list `Einkauf` shared by another account
- **THEN** `Einkauf` appears in the title menu of the shopping list and its items are downloaded

#### Scenario: Creating a list
- **WHEN** the user creates the list `Drogerie`
- **THEN** the list exists in Nextcloud, Kombu uses it, and the shopping list shows it

#### Scenario: Managing offline
- **WHEN** the user opens "Manage lists" without network
- **THEN** Kombu says that the account's lists cannot be loaded and still shows the chosen lists

### Requirement: Switching lists
The title of the shopping list SHALL name the open list and open a menu with every list chosen for shopping and "Manage lists". Kombu SHALL remember the list opened last. Without a list chosen for shopping, the shopping list SHALL say so and offer to choose or create one.

#### Scenario: Two lists
- **WHEN** the user has chosen `Einkauf` and `Drogerie`, opens `Drogerie` and starts Kombu again
- **THEN** the shopping list shows `Drogerie`, and the title menu offers `Einkauf`

#### Scenario: No list yet
- **WHEN** the user opens the shopping list before choosing any list
- **THEN** Kombu explains that no list is chosen and offers "Manage lists"

#### Scenario: Only the chore list
- **WHEN** the only list Kombu uses is the chore list
- **THEN** the shopping list explains that no list is chosen and offers "Manage lists"

## ADDED Requirements

### Requirement: The chore list is not a shopping list
The screen to manage lists SHALL show the chore list as used for chores and SHALL NOT offer to choose it for shopping.

#### Scenario: The chore list is not offered
- **WHEN** the user uses `Haushalt` as the chore list and opens "Manage lists"
- **THEN** `Haushalt` is shown as used for chores, cannot be chosen, and does not appear in the title menu
