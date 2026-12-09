# Spec Delta

## ADDED Requirements

### Requirement: Category symbols
Every item in the list SHALL start with a symbol for its first category. A category that counts as a catalog group in any catalog language SHALL show that group's symbol and color. Any other category SHALL show its first letter on a color that is the same for that category, ignoring case, on every device. An item without category SHALL show a neutral symbol. Screen readers SHALL announce the category, or that the item has none, with the item.

#### Scenario: A catalog group
- **WHEN** the list holds `Milch` and `Joghurt` with the category `Kühlregal`
- **THEN** both rows start with the symbol and color of the group cold shelf

#### Scenario: A group name in the other language
- **WHEN** the app language is English and an item has the category `Kühlregal`, written by a member who uses Kombu in German
- **THEN** the item shows the same symbol and color as an item with the category `Cold shelf`

#### Scenario: A category of the household
- **WHEN** one item has the category `Kasse` and another the category `kasse`
- **THEN** both show the letter `K` on the same color, on this device and on the device of every other member

#### Scenario: Without category
- **WHEN** an item `Batterien` has no category
- **THEN** it shows the neutral symbol, and a screen reader announces that it has no category

### Requirement: Layout of an item
Each row of the list SHALL show, from start to end, the category symbol, the name with any markers below it, the quantity, and the checkbox. The quantity SHALL be aligned at the end, next to the checkbox, so the quantities of all rows form one column. A done item SHALL show its symbol dimmed and its name struck through.

#### Scenario: Name first
- **WHEN** the list holds `Mehl` with the quantity 500 g and `Brot` without quantity
- **THEN** both names start at the same position after their symbols, `500 g` stands at the end of the row of `Mehl` before its checkbox, and the row of `Brot` shows no quantity

#### Scenario: A done item
- **WHEN** the user ticks off `Milch` with the category `Kühlregal`
- **THEN** `Milch` appears in "Done" with the dimmed symbol of the cold shelf and its name struck through

## MODIFIED Requirements

### Requirement: Items grouped by category
The shopping list SHALL show the open items of the list, grouped by their first category, and alphabetically within a group, ignoring case. Groups of the catalog SHALL come first, in the catalog's order, followed by the other categories alphabetically, and items without category SHALL form one group at the end. The groups SHALL have no header; they are recognized by the category symbols of their items. The list SHALL update as soon as the local copy changes, also through a sync.

#### Scenario: Groups
- **WHEN** the list holds `Milch` and `Joghurt` with the category `Kühlregal`, `Brot` with `Bäcker`, and `Batterien` without category
- **THEN** the list shows `Joghurt` and `Milch` with the symbol of `Kühlregal`, then `Brot` with the letter `B` of `Bäcker`, then `Batterien` with the neutral symbol, and no group name is shown as a header

#### Scenario: Store order
- **WHEN** the list holds `Erbsen` in `Tiefkühl`, `Äpfel` in `Obst & Gemüse` and `Käse` in `Kühlregal`
- **THEN** the items appear as `Äpfel`, `Käse`, `Erbsen`, in this order

#### Scenario: Item added elsewhere
- **WHEN** a sync downloads an item that another member added while the list is open
- **THEN** the item appears in its group without any action by the user

### Requirement: Adding items
The shopping list SHALL offer an input field at the top, below the title, to add an item by name. After adding, the field SHALL be empty and ready for the next item. Leading and trailing spaces SHALL be removed, and an empty name SHALL add nothing. A name that equals an open item of the list, ignoring case, SHALL NOT be added again; Kombu SHALL point out the existing item instead. Adding SHALL work without network.

#### Scenario: Several items in a row
- **WHEN** the user types `Milch`, confirms, types `Brot` and confirms
- **THEN** both items are in the list and the field is ready for the next item

#### Scenario: Already on the list
- **WHEN** `Milch` is open in the list and the user adds `milch`
- **THEN** no second item is added and Kombu points out `Milch`

#### Scenario: Field at the top
- **WHEN** the user opens a list they may change
- **THEN** the input field is shown below the title and above the items

### Requirement: Suggestions while typing
From the first letter in the input field, Kombu SHALL show up to eight suggestions below it: names whose start or the start of one of their words equals the typed name, ignoring case; for a catalog item, the first of its spellings that matches. Done items of the open list SHALL come first, the latest ticked off first, then catalog items of the app language, alphabetically. Names open in the list SHALL NOT be suggested, and each name SHALL appear once. Suggestions SHALL work without network.

#### Scenario: History first
- **WHEN** `Milch` was ticked off yesterday, `Mehl` last week, and the user types `m`
- **THEN** the suggestions start with `Milch` and `Mehl`, followed by catalog items such as `Mais` and `Mango`

#### Scenario: Open items are not suggested
- **WHEN** `Milch` is open in the list and the user types `mi`
- **THEN** `Milch` is not among the suggestions

#### Scenario: A word of the name
- **WHEN** `Griechischer Joghurt` was ticked off and the user types `jo`
- **THEN** `Griechischer Joghurt` is suggested

#### Scenario: Below the field
- **WHEN** the user types `m`
- **THEN** the suggestions are shown between the input field and the items

### Requirement: Quantities of items
An item SHALL have no quantity, a count, or an amount in one of the units gram, kilogram, millilitre, litre, package, can and bunch. The quantity SHALL be stored apart from the name, as a language-neutral value: a number with `.` as decimal separator, followed by a space and the unit's code (`g`, `kg`, `ml`, `l`, `package`, `can`, `bunch`) unless it is a count. The list SHALL show the quantity at the end of the item's row, with the unit name and the number format of the app language.

#### Scenario: Shown in the app language
- **WHEN** an item `Milch` has the stored quantity `1.5 l` and the app language is German
- **THEN** the list shows `1,5 l` at the end of the row of `Milch`, and the item is sorted and grouped as `Milch`

#### Scenario: Same quantity in every language
- **WHEN** one member sets `2 package` on `Butter` in German and another member uses Kombu in English
- **THEN** the first sees `2 Packungen` and the second sees `2 packages`

#### Scenario: Unknown quantity
- **WHEN** an item has a stored quantity that Kombu cannot read, such as one written by a newer version
- **THEN** the list shows the stored text as it is, and Kombu keeps it unchanged unless the user sets another quantity

### Requirement: Setting a quantity by touch
The item details SHALL offer the quantity as chips only: one chip per unit, with "piece" for a count, and the typical values of the chosen unit, and a chip to clear the quantity. Choosing a value SHALL set the quantity in that unit. A quantity that has no chip SHALL be shown as an extra chip that is selected, so it stays unless the user chooses another. The quantity SHALL be saved with the other details.

#### Scenario: Two packages
- **WHEN** the user opens `Butter`, chooses the unit "package" and the value `2`
- **THEN** after closing the details the list shows `2 packages` in the row of `Butter`

#### Scenario: A value without chip
- **WHEN** the user opens `Mehl` with the quantity `300 g`
- **THEN** the details show the unit "g" with a selected chip `300 g` beside the typical values

#### Scenario: Clearing
- **WHEN** the user opens `Milch` with the quantity `2` and clears the quantity
- **THEN** the list shows `Milch` without a quantity

### Requirement: Sync status of the shopping list
The shopping list SHALL show the state of the sync of its lists as a status light in its title bar, with the full status on tap, and SHALL sync when pulled down (spec sync-indicator). It SHALL show no separate status line above the items. Every change the user makes SHALL lead to a sync shortly after when a network is available.

#### Scenario: Offline in the supermarket
- **WHEN** the user ticked off three items without network
- **THEN** the light is yellow, and tapping it shows that the server cannot be reached and that three changes are pending

#### Scenario: Back online
- **WHEN** the network returns after those changes
- **THEN** a sync runs without action by the user, the pending count goes back to zero, and the light turns green

#### Scenario: No status line
- **WHEN** the user opens the shopping list
- **THEN** the input field follows the title bar directly, with no line about the last sync between them
