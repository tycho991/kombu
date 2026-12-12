# Spec Delta

## MODIFIED Requirements

### Requirement: Managing lists
Kombu SHALL offer a screen to manage the lists it uses for shopping. It SHALL show the account's task lists from the server with their name and color, a share symbol when they are shared, and whether the account may only read them. The user SHALL be able to choose a list, to create a new one by name, and to stop using a chosen list. Without network, the screen SHALL say that the lists cannot be loaded, and SHALL still show the chosen lists and let the user stop using them.

#### Scenario: Choosing a shared list
- **WHEN** the user opens "Manage lists" and chooses the list `Einkauf` shared by another account
- **THEN** `Einkauf` appears in the title menu of the shopping list and its items are downloaded

#### Scenario: Creating a list
- **WHEN** the user creates the list `Drogerie`
- **THEN** the list exists in Nextcloud, Kombu uses it, and the shopping list shows it

#### Scenario: Managing offline
- **WHEN** the user opens "Manage lists" without network
- **THEN** Kombu says that the account's lists cannot be loaded and still shows the chosen lists

#### Scenario: Shared lists are marked
- **WHEN** the user opens "Manage lists" with the list `Einkauf` shared by another account and the own list `Drogerie` shared with nobody
- **THEN** `Einkauf` shows the share symbol and no text about sharing, and `Drogerie` shows no share symbol
