# Spec Delta

## ADDED Requirements

### Requirement: Quantities of items
An item SHALL have no quantity, a count, or an amount in one of the units gram, kilogram, millilitre, litre, package, can and bunch. The quantity SHALL be stored apart from the name, as a language-neutral value: a number with `.` as decimal separator, followed by a space and the unit's code (`g`, `kg`, `ml`, `l`, `package`, `can`, `bunch`) unless it is a count. The list SHALL show the quantity in front of the name, with the unit name and the number format of the app language.

#### Scenario: Shown in the app language
- **WHEN** an item `Milch` has the stored quantity `1.5 l` and the app language is German
- **THEN** the list shows `1,5 l` in front of `Milch`, and the item is sorted and grouped as `Milch`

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
- **THEN** after closing the details the list shows `2 packages` in front of `Butter`

#### Scenario: A value without chip
- **WHEN** the user opens `Mehl` with the quantity `300 g`
- **THEN** the details show the unit "g" with a selected chip `300 g` beside the typical values

#### Scenario: Clearing
- **WHEN** the user opens `Milch` with the quantity `2` and clears the quantity
- **THEN** the list shows `Milch` without a quantity

### Requirement: Typing a quantity with the name
A count from 1 to 99 or an amount in a unit of the item quantities, typed in front of the name in the input field, SHALL become the quantity of the new item, and the rest of the text its name. Ranges, approximate quantities and any other text SHALL stay part of the name.

#### Scenario: Quantity typed with the name
- **WHEN** the user adds `500g Mehl` and then `2 Äpfel`
- **THEN** the list holds `Mehl` with the quantity 500 g and `Äpfel` with the quantity 2

#### Scenario: Text that is not a quantity
- **WHEN** the user adds `2-3 Zwiebeln`, `ca. 200 g Käse` or `4711 Echt Kölnisch Wasser`
- **THEN** each is added with the whole text as name and without quantity

### Requirement: Adding to an item already on the list
When the user adds a name that is already open in the list, Kombu SHALL, besides pointing out the item, offer to add the typed quantity to it, where the two quantities can be added up. An item or an input without quantity SHALL count as one piece.

#### Scenario: Adding to the quantity
- **WHEN** `Mehl` with 500 g is open, the user adds `1 kg Mehl` and accepts the offer to add it
- **THEN** the list holds one `Mehl` with the quantity 1,5 kg

#### Scenario: One more
- **WHEN** `Milch` without quantity is open, the user adds `milch` and accepts the offer
- **THEN** the list holds one `Milch` with the quantity 2

#### Scenario: Quantities that do not add up
- **WHEN** `Butter` with 1 package is open and the user adds `250 g Butter`
- **THEN** no second item is added, Kombu points out `Butter`, and it offers nothing to add

## MODIFIED Requirements

### Requirement: Editing and deleting items
Tapping an item SHALL open its details, where the user can rename it, set or clear its category and its quantity, and delete it. For the category, Kombu SHALL offer the categories used in the list and accept a new one. Deleting SHALL ask for no confirmation but offer to undo for a few seconds.

#### Scenario: Giving a category
- **WHEN** the user opens `Batterien` and chooses the new category `Drogerie`
- **THEN** `Batterien` moves into the group `Drogerie`

#### Scenario: Deleting with undo
- **WHEN** the user deletes `Brot` and taps "Undo" right away
- **THEN** `Brot` is in the list again and nothing is deleted on the server

### Requirement: Conflicts on items
An item in conflict SHALL be marked in the list. Tapping it SHALL open a conflict view that shows the user's version and the server version of the item's name, quantity, category and whether it is done, and offers "Keep mine" and "Take the server's". For an item deleted on one side and changed on the other, the view SHALL say which side deleted it and offer the same two choices.

#### Scenario: Renamed on both sides
- **WHEN** `Milch` was renamed to `Vollmilch` here and to `Hafermilch` by another member
- **THEN** the item is marked, and its conflict view shows `Vollmilch` and `Hafermilch` with both choices

#### Scenario: Taking the server's
- **WHEN** the user takes the server's version in that conflict
- **THEN** the item is `Hafermilch` and no longer marked

#### Scenario: Quantity changed on both sides
- **WHEN** this device set `Milch` to 2 and another member set it to 3
- **THEN** the item is marked, and its conflict view shows the quantities 2 and 3 with both choices

#### Scenario: Quantity and ticking off
- **WHEN** this device set `Milch` to 2 and another member ticked it off
- **THEN** the sync merges both: `Milch` is done with the quantity 2, and nothing is marked
