# Spec Delta

## ADDED Requirements

### Requirement: Suggestions while typing
From the first letter in the input field, Kombu SHALL show up to eight suggestions above it: names whose start or the start of one of their words equals the typed name, ignoring case; for a catalog item, the first of its spellings that matches. Done items of the open list SHALL come first, the latest ticked off first, then catalog items of the app language, alphabetically. Names open in the list SHALL NOT be suggested, and each name SHALL appear once. Suggestions SHALL work without network.

#### Scenario: History first
- **WHEN** `Milch` was ticked off yesterday, `Mehl` last week, and the user types `m`
- **THEN** the suggestions start with `Milch` and `Mehl`, followed by catalog items such as `Mais` and `Mango`

#### Scenario: Open items are not suggested
- **WHEN** `Milch` is open in the list and the user types `mi`
- **THEN** `Milch` is not among the suggestions

#### Scenario: A word of the name
- **WHEN** `Griechischer Joghurt` was ticked off and the user types `jo`
- **THEN** `Griechischer Joghurt` is suggested

### Requirement: Choosing a suggestion
Tapping a suggestion SHALL add it as if its name had been typed, with a quantity typed in front of the name, and SHALL empty the field for the next item.

#### Scenario: With a quantity
- **WHEN** the user types `2 mi` and taps the suggestion `Milch`
- **THEN** the list holds `Milch` with the quantity 2, and the field is empty

### Requirement: Recently bought
When the input field is focused and empty, Kombu SHALL show up to eight done items of the open list as suggestions, the latest ticked off first, without names open in the list.

#### Scenario: Before typing
- **WHEN** the user ticked off `Brot` today and `Butter` two weeks ago, and taps into the empty field
- **THEN** the suggestions are `Brot` and then `Butter`

### Requirement: Adding an item bought before
When the user adds a name that is not open in the list but equals a done item of the list, ignoring case, Kombu SHALL open that item again instead of creating a new one: of several, the one ticked off last. The item SHALL keep its name and category, and its quantity SHALL become the typed one or none. This SHALL work without network.

#### Scenario: Milk again
- **WHEN** `Milch` in `Kühlregal` with the quantity 2 was ticked off last week and the user adds `milch`
- **THEN** `Milch` is open again in `Kühlregal` without quantity, and the list on the server holds no second `Milch`

#### Scenario: Reopened with a quantity
- **WHEN** `Mehl` was ticked off and the user adds `1 kg Mehl`
- **THEN** `Mehl` is open again with the quantity 1 kg

### Requirement: Categories for new items
An item that the user adds, and an item that is opened again without a category, SHALL get the category of an item of the same name, ignoring case, in one of the chosen lists, preferring the open list. Without one, it SHALL get the group from the catalog of the app language, and otherwise none. Kombu SHALL NOT change the category of items that the user does not add.

#### Scenario: From the catalog
- **WHEN** the app language is German, no list holds `Äpfel`, and the user adds `Äpfel`
- **THEN** `Äpfel` is in the group `Obst & Gemüse`

#### Scenario: Learned by the household
- **WHEN** a member gave `Batterien` the category `Kasse` in the list `Einkauf`, and the user adds `Batterien` to the list `Drogerie`
- **THEN** `Batterien` is in the group `Kasse` there, not in the catalog's `Haushalt`

#### Scenario: Unknown item
- **WHEN** the user adds `Geburtstagskarte für Oma`, which no list and no catalog item knows
- **THEN** the item is in the group without category

#### Scenario: Existing items stay
- **WHEN** a list holds `Batterien` without category, created in another app
- **THEN** Kombu leaves it without category until the user gives it one, or until it is done and the user adds `Batterien` again

## MODIFIED Requirements

### Requirement: Items grouped by category
The shopping list SHALL show the open items of the list, grouped by their first category, and alphabetically within a group, ignoring case. Groups of the catalog SHALL come first, in the catalog's order, followed by the other categories alphabetically, and items without a category SHALL form one group at the end. The list SHALL update as soon as the local copy changes, also through a sync.

#### Scenario: Groups
- **WHEN** the list holds `Milch` and `Joghurt` with the category `Kühlregal`, `Brot` with `Bäcker`, and `Batterien` without category
- **THEN** the list shows the group `Kühlregal` with `Joghurt` and `Milch`, then `Bäcker` with `Brot`, then a group without category with `Batterien`

#### Scenario: Store order
- **WHEN** the list holds `Erbsen` in `Tiefkühl`, `Äpfel` in `Obst & Gemüse` and `Käse` in `Kühlregal`
- **THEN** the groups are `Obst & Gemüse`, `Kühlregal`, `Tiefkühl`, in this order

#### Scenario: Item added elsewhere
- **WHEN** a sync downloads an item that another member added while the list is open
- **THEN** the item appears in its group without any action by the user
