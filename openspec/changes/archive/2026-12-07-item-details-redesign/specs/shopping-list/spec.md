# Spec Delta

## MODIFIED Requirements

### Requirement: Editing and deleting items
Tapping an item SHALL open its details, where the user can rename it, set or clear its category and its quantity, and delete it. For the category, Kombu SHALL offer the categories used in the list and accept a new one. Saving the details SHALL store the name, the category and the quantity together: either all of the changes are stored or none of them, and a sync SHALL never upload the item with only part of them. Deleting SHALL ask for no confirmation but offer to undo for a few seconds.

#### Scenario: Giving a category
- **WHEN** the user opens `Batterien` and chooses the group `Drogerie` in the details
- **THEN** `Batterien` moves into the group `Drogerie`

#### Scenario: Deleting with undo
- **WHEN** the user taps the delete button beside the name of `Brot` and taps "Undo" right away
- **THEN** `Brot` is in the list again and nothing is deleted on the server

#### Scenario: Name, category and quantity at once
- **WHEN** the user opens `Milch`, renames it to `Hafermilch`, clears its category and sets the quantity `2`
- **THEN** `Hafermilch` with the quantity 2 and without a category is stored as one change, and the next sync uploads all three changes together

## ADDED Requirements

### Requirement: Layout of the item details
The item details SHALL show, from top to bottom, the name with a delete button beside it, the quantity, and the category. They SHALL have no button to finish: closing them by swiping, going back or tapping outside SHALL store the changes.

#### Scenario: Closing stores
- **WHEN** the user opens `Milch`, sets the quantity `2` and closes the details with the back gesture
- **THEN** the list shows `Milch` with the quantity 2, without the user having tapped any button to finish

#### Scenario: Delete beside the name
- **WHEN** the user opens `Brot`
- **THEN** the delete button is beside the name field, and the details show no "Done" button

### Requirement: Setting a quantity with a wheel
The item details SHALL offer the quantity as a horizontal wheel of numbers. Swiping SHALL turn the wheel, which comes to rest with the chosen position at its center; while it rests, tapping another number SHALL center and choose it, and a touch while it turns SHALL only stop it. The first position SHALL mean no quantity, the others the steps of the unit, growing from fine to coarse. Choosing a position SHALL set or clear the quantity, shown in the app language at the end of the quantity heading.

#### Scenario: Two packages
- **WHEN** the user opens `Butter` with the unit "package" and turns the wheel to `2`
- **THEN** the heading shows `2 packages`, and after closing the details the list shows `2 packages` in the row of `Butter`

#### Scenario: Tapping a number
- **WHEN** the wheel of `Eier` is at `9` and the user taps the `10` beside it
- **THEN** `10` moves to the center, and the heading shows `10`

#### Scenario: Steps of each unit
- **WHEN** the wheel is shown for a unit
- **THEN** its steps after the position for no quantity are, for that unit:

| Unit | Steps |
|---|---|
| piece (a count) | 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 18, 20, 24, 25, 30, 40, 50, 60, 75, 100 |
| g | 10, 20, 25, 50, 75, 100, 125, 150, 200, 250, 300, 400, 500, 750, 1000, 1500, 2000, 2500, 3000, 4000, 5000 |
| kg | 0.25, 0.5, 0.75, 1, 1.5, 2, 2.5, 3, 4, 5, 7.5, 10, 15, 20, 25, 30, 40, 50 |
| ml | 10, 20, 50, 100, 125, 150, 200, 250, 300, 330, 400, 500, 750, 1000, 1500, 2000, 2500, 3000, 4000, 5000 |
| l | 0.2, 0.25, 0.33, 0.5, 0.7, 0.75, 1, 1.5, 2, 3, 4, 5, 6, 10, 12, 15, 20, 25, 30, 40, 50 |
| package | 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 18, 20, 24, 25, 30, 40, 50 |
| can | 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 18, 20, 24, 25, 30, 40, 50 |
| bunch | 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30, 40, 50 |

#### Scenario: Clearing
- **WHEN** the user opens `Milch` with the quantity `2` and turns the wheel to its first position
- **THEN** the list shows `Milch` without a quantity

#### Scenario: A quantity Kombu cannot read
- **WHEN** the user opens an item whose stored quantity Kombu cannot read and closes the details without changing the quantity
- **THEN** the heading showed the stored text as it is, the wheel was at its first position, and the stored quantity is unchanged

### Requirement: Quantities between the steps of the wheel
A readable quantity in the wheel's unit that is not a step SHALL get its own position among the steps, in order of size, and be chosen. It SHALL be kept until the user chooses another position, and its position SHALL stay in the wheel while the details are open.

#### Scenario: A value without step
- **WHEN** the user opens `Saft` with the quantity `0.4 l` and closes the details without turning the wheel
- **THEN** the wheel showed `0.4` chosen between `0.33` and `0.5`, the heading showed `0.4 l`, and `Saft` keeps the quantity `0.4 l`

#### Scenario: Back to a value without step
- **WHEN** the user opens `Saft` with the quantity `0.4 l`, turns the wheel to `0.5` and back to `0.4`
- **THEN** `Saft` keeps the quantity `0.4 l`

#### Scenario: Beyond the last step
- **WHEN** the user opens `Servietten` with the quantity `200`
- **THEN** the wheel shows `200` chosen after `100`, its last step

### Requirement: Feedback of the wheel
Each position that passes the center while the user turns the wheel, or after a tap on a number, SHALL give a light haptic tick, unless touch feedback is turned off in the system settings; positions that pass within one frame MAY share a tick. Opening the details, choosing a unit and typing a quantity SHALL NOT tick. Screen readers SHALL announce the wheel as an adjustable control with the chosen quantity and SHALL let the user move it one position at a time.

#### Scenario: Ticks while turning
- **WHEN** touch feedback is on and the user turns the wheel of `Eier` from `1` to `4`
- **THEN** the phone ticks three times, once for each position that passed the center

#### Scenario: With a screen reader
- **WHEN** a screen reader user focuses the wheel of `Butter` at `2 packages` and increases it once
- **THEN** the wheel is at `3`, and the screen reader announces `3 packages`

### Requirement: The unit and typed quantities
The wheel SHALL show the unit's name, spelled out in the app language, with an arrow under its center. Tapping the number resting at the center SHALL open the choice of units and a field for a typed quantity. A typed count from 1 to 99 or an amount in one of the units SHALL set the quantity and its unit; other text SHALL be marked as not readable and SHALL NOT change the quantity. Choosing another unit SHALL keep the number when it is a step of that unit and clear the quantity otherwise.

#### Scenario: The unit spelled out
- **WHEN** the app language is German and the user opens an item with the quantity `1.5 l`
- **THEN** the wheel shows `Liter` under its center, and the heading shows `1,5 l`

#### Scenario: Opening the unit choice
- **WHEN** the user opens `Mehl` with the quantity `500 g` and taps `500` at the center of the wheel
- **THEN** the choice of units and the field for a typed quantity open, and the quantity stays `500 g`

#### Scenario: A tap during a turn
- **WHEN** the wheel of `Mehl` still turns towards `500` and the user taps `500`
- **THEN** the touch stops the turn, the choice of units stays closed, and the number nearest the center is chosen; only a tap on the number resting at the center opens the choice

#### Scenario: The unit for a screen reader
- **WHEN** a screen reader user focuses the wheel of `Eier` with the quantity `9`
- **THEN** the screen reader announces `9` with the unit `Stück`, and offers to choose the unit

#### Scenario: Typing a bottle size
- **WHEN** the app language is German and the user taps the center of the wheel of `Quittensaft` and types `0,7 l`
- **THEN** the quantity is `0.7 l`, and the wheel shows `Liter`

#### Scenario: Typing a value without step
- **WHEN** the user taps the center of the wheel of `Saft` and types `0,4 l`
- **THEN** the quantity is `0.4 l`, and the wheel shows `0.4` chosen between `0.33` and `0.5`

#### Scenario: Text that is not a quantity
- **WHEN** the user opens `Mehl` with the quantity `500 g`, taps the center of the wheel and types `etwa zwei`
- **THEN** the field is marked as not readable, and `Mehl` keeps `500 g`

#### Scenario: Another unit with the same number
- **WHEN** the user opens `Butter` with the quantity `2` and chooses the unit "package"
- **THEN** the quantity is `2 package`

#### Scenario: Another unit without that step
- **WHEN** the user opens `Saft` with the quantity `1.5 l` and chooses the unit "g"
- **THEN** the item has no quantity, and the wheel is at its first position with the steps of grams

### Requirement: Unit given in advance
When the details open, the wheel SHALL use the unit of the item's readable quantity. Without one, it SHALL use the unit of the readable quantity of an item with the same name, ignoring case, in one of the chosen lists, preferring the open list, and otherwise a count. Giving the unit in advance SHALL NOT set a quantity.

#### Scenario: From the item
- **WHEN** the user opens `Mehl` with the quantity `500 g`
- **THEN** the wheel shows "g" spelled out and has the steps of grams

#### Scenario: Learned from the list
- **WHEN** a done item `Milch` in the open list had the quantity `1 l`, and the user opens a new item `milch` without quantity
- **THEN** the wheel shows "litre" spelled out, and `milch` has no quantity until the user sets one

#### Scenario: Nothing to learn from
- **WHEN** the user opens `Geburtstagskarte`, which has no quantity and no namesake with one
- **THEN** the wheel has the steps of a count

### Requirement: Category grid in the item details
The item details SHALL offer the categories as a grid of round symbols: the catalog groups in their order, with their symbols and colors, then the own categories used in the list in alphabetical order with their letters and colors, then a button for a new category and a button to manage categories. An own category is one that is no catalog group in any catalog language; own categories differing only in case SHALL appear once.

#### Scenario: Groups first
- **WHEN** the list uses the categories `Kasse` and `Kühlregal`, and the user opens an item
- **THEN** the grid shows the thirteen groups in their order, `Kühlregal` among them only once, then `Kasse` as the letter `K`, then the buttons for a new category and for managing categories

#### Scenario: Same category in two spellings
- **WHEN** one item has the category `Kasse` and another `kasse`
- **THEN** the grid shows one letter circle for it

### Requirement: Two rows of the category grid
The category grid SHALL have exactly two rows, SHALL be filled column by column in its order, and SHALL scroll sideways when its columns do not fit. When they do not fit, the last visible column SHALL be cut by about half at the edge, so that the user sees there are more. The symbols SHALL show no names. When the details open, the grid SHALL be scrolled so that the chosen category is visible.

#### Scenario: Two rows that scroll
- **WHEN** the grid shows the thirteen groups, two own categories and the two buttons on a phone 411 dp wide
- **THEN** the grid has two rows, its first column shows `Obst & Gemüse` above `Brot & Backwaren`, the last visible column is cut at the right edge, and swiping left shows the remaining columns

#### Scenario: The chosen category out of view
- **WHEN** the list uses the own category `Baumarkt` and the user opens `Schrauben` in it
- **THEN** the grid is scrolled so that `Baumarkt` is visible and ringed

### Requirement: Choosing a category in the grid
Tapping a symbol in the grid SHALL make it the item's category, and tapping the chosen one again SHALL clear it. The chosen category SHALL be marked with a ring and its name shown at the end of the category heading; without one, the heading SHALL say so. A group chosen in the grid SHALL be stored with its name in the app language. Screen readers SHALL announce each symbol's name and whether it is chosen.

#### Scenario: Choosing and clearing
- **WHEN** the user opens `Apfelsaft`, taps `Getränke` and then taps `Getränke` again
- **THEN** after the first tap `Getränke` is ringed and named in the heading, and after the second the heading says that there is no category

#### Scenario: A group written in the other language
- **WHEN** the app language is English and the user opens an item with the category `Kühlregal`
- **THEN** the group cold shelf is ringed, and the category stays `Kühlregal` unless the user chooses another

### Requirement: New category from the item details
The button for a new category SHALL ask for a name. A name equal to a category in the grid, ignoring case, SHALL choose that category; any other name SHALL become the item's category and appear in the grid.

#### Scenario: A new category
- **WHEN** the user opens `Schrauben`, taps the button for a new category and enters `Baumarkt`
- **THEN** `Baumarkt` is ringed as the category of `Schrauben` and shown in the grid as the letter `B`

#### Scenario: A name that exists
- **WHEN** the list uses `Kasse` and the user enters `kasse` as a new category
- **THEN** the category `Kasse` is chosen and no second circle appears

### Requirement: Managing the categories of a list
The button to manage categories SHALL open a screen for the open list. It SHALL list the own categories of the list with the number of items that have them, and offer to rename and remove each. It SHALL list the catalog groups, each with a switch that hides it from the grid. For a list the account may only read, it SHALL NOT offer to rename or remove.

#### Scenario: Own categories with their items
- **WHEN** three items of the list have the category `Kasse` and one has `Baumarkt`, and the user opens the screen
- **THEN** it lists `Kasse` with 3 items and `Baumarkt` with 1 item, each with actions to rename and remove

#### Scenario: A read-only list
- **WHEN** the account may only read the open list and the user opens the screen
- **THEN** it offers neither renaming nor removing, and still offers the switches for the groups

### Requirement: Renaming an own category
Renaming an own category SHALL change it, ignoring case, on every item of the open list that has it, open or done, each item as its own pending change, all stored together or not at all. A new name equal to another category of the list, ignoring case, SHALL merge both. Items in conflict SHALL keep their category, and Kombu SHALL say how many were left out.

#### Scenario: Rename
- **WHEN** the user renames `Kasse`, which three items have, to `An der Kasse`
- **THEN** the three items have the category `An der Kasse`, and the next sync uploads three changes

#### Scenario: Merging
- **WHEN** the user renames `Baumarkt` to `kasse` while `Kasse` exists
- **THEN** the grid and the list show one category for both, and the items of `Baumarkt` are in its group

#### Scenario: An item in conflict
- **WHEN** one of three items with `Kasse` is in conflict and the user renames `Kasse`
- **THEN** two items are renamed, and Kombu says that one item was left out because of a conflict

### Requirement: Removing an own category
Removing an own category SHALL first ask, naming the number of items that have it. When confirmed, it SHALL take the category, ignoring case, from every item of the open list that has it, open or done, each item as its own pending change, all stored together or not at all. Items in conflict SHALL keep it, and Kombu SHALL say how many were left out.

#### Scenario: Remove after asking
- **WHEN** the user removes `Baumarkt`, which one item has, and confirms
- **THEN** that item has no category, and `Baumarkt` is no longer in the grid

#### Scenario: Not confirmed
- **WHEN** the user removes `Kasse` and cancels the question
- **THEN** no item changes

### Requirement: Hiding groups from the grid
A group hidden with its switch SHALL NOT appear in the grid of the item details on this device, unless it is the category of the open item. Hiding SHALL NOT change any item, SHALL NOT be uploaded, and SHALL hold for every list on the device until the user shows the group again.

#### Scenario: A hidden group
- **WHEN** the user hides `Fleisch & Fisch` and opens `Brot`
- **THEN** the grid has no symbol for `Fleisch & Fisch`

#### Scenario: The item's own group stays visible
- **WHEN** `Fleisch & Fisch` is hidden and the user opens `Hackfleisch` in that group
- **THEN** the grid shows `Fleisch & Fisch`, ringed, and items in that group keep it

## REMOVED Requirements

### Requirement: Setting a quantity by touch
**Reason**: The quantity chips are replaced by a wheel with more steps per unit, the unit under its center and a field for a typed quantity.
**Migration**: See the requirements "Setting a quantity with a wheel" and "The unit and typed quantities". Stored quantities keep their format; every former chip value is a step of the wheel.
