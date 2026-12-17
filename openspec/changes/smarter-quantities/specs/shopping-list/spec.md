## MODIFIED Requirements

### Requirement: The unit and typed quantities
The wheel SHALL show the unit's name, spelled out in the app language, with an arrow under its center. Tapping the number resting at the center SHALL open the choice of units and a field for a typed quantity. A typed quantity Kombu can read SHALL set the quantity and its unit; other text SHALL be marked as not readable and SHALL NOT change the quantity. Choosing another unit SHALL change the quantity as "Changing the unit" says.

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
When the details open, the wheel SHALL use the unit of the item's readable quantity. Without one, it SHALL use the unit of the suggested quantity, then the unit of the readable quantity of an item with the same name, ignoring case, in one of the chosen lists, preferring the open list, and otherwise a count. Giving the unit in advance SHALL NOT set a quantity.

#### Scenario: From the item
- **WHEN** the user opens `Mehl` with the quantity `500 g`
- **THEN** the wheel shows "g" spelled out and has the steps of grams

#### Scenario: From the suggestion
- **WHEN** `Mehl` was mostly ticked off with `1 kg`, an open item `Mehl` in another chosen list has `500 g`, and the user opens `Mehl` without quantity in the open list
- **THEN** the wheel shows "kg" spelled out and rests at the suggested `1`

#### Scenario: Learned from the list
- **WHEN** a done item `Milch` in the open list had the quantity `1 l`, and the user opens a new item `milch` without quantity
- **THEN** the wheel shows "litre" spelled out, and `milch` has no quantity until the user sets one

#### Scenario: Nothing to learn from
- **WHEN** the user opens `Geburtstagskarte`, which has no quantity, no suggestion and no namesake with one
- **THEN** the wheel has the steps of a count

## ADDED Requirements

### Requirement: Reading a typed quantity
Kombu SHALL read a typed count from 1 to 99 and an amount in one of the units of the item quantities. A number typed without unit SHALL be an amount in the unit the wheel showed when the user started typing, with at most three decimals; while the wheel shows a count, it SHALL be a count from 1 to 99 as before.

#### Scenario: Grams without typing the unit
- **WHEN** the wheel of `Mehl` shows grams and the user types `750` in the field
- **THEN** the quantity is `750 g`, and the wheel shows `750` in grams

#### Scenario: A decimal in kilograms
- **WHEN** the app language is German, the wheel of `Kartoffeln` shows kilograms and the user types `1,5`
- **THEN** the quantity is `1.5 kg`

#### Scenario: Every key in the same unit
- **WHEN** the wheel of `Mehl` shows grams and the user types `7`, then `75`, then `750`
- **THEN** the quantity is `7 g`, then `75 g`, then `750 g`

#### Scenario: A typed unit wins
- **WHEN** the wheel of `Mehl` shows grams and the user types `1 kg`
- **THEN** the quantity is `1 kg`, and the wheel shows kilograms

#### Scenario: A count stays a count
- **WHEN** the wheel of `Eier` shows a count and the user types `1,5`
- **THEN** the field is marked as not readable, and the quantity does not change

### Requirement: Changing the unit
Choosing kilograms for a quantity in grams, or grams for one in kilograms, SHALL convert the number, and so SHALL millilitres and litres. A converted number that is no step SHALL get its own position between the steps; one with more than three decimals SHALL clear the quantity. For every other change of unit, the number SHALL stay when it is a step of the new unit, and the quantity SHALL be cleared otherwise.

#### Scenario: Grams to kilograms
- **WHEN** the user opens `Mehl` with the quantity `500 g` and chooses the unit "kg"
- **THEN** the quantity is `0.5 kg`, and the wheel shows `0.5` chosen in kilograms

#### Scenario: Litres to millilitres
- **WHEN** the user opens `Cola` with the quantity `0.33 l` and chooses the unit "ml"
- **THEN** the quantity is `330 ml`

#### Scenario: A converted number without step
- **WHEN** the user opens `Butter` with the quantity `125 g` and chooses the unit "kg"
- **THEN** the quantity is `0.125 kg`, and the wheel shows `0.125` chosen before `0.25`, the first step of kilograms

#### Scenario: Too small to convert
- **WHEN** the user opens `Safran` with the quantity `0.1 g` and chooses the unit "kg"
- **THEN** the item has no quantity, and the wheel is at its first position with the steps of kilograms

### Requirement: Suggested quantity
When the details of an item without quantity open, the wheel SHALL rest at the item's most likely quantity, if Kombu knows one, shown fainter than a chosen number. The heading SHALL still show no quantity, and closing the details without choosing SHALL store none. Tapping the suggested number at the center SHALL choose it; turning the wheel to another position SHALL choose that one. A suggestion that is no step SHALL get its own position.

#### Scenario: Milk as usual
- **WHEN** `Milch` was mostly ticked off with `1 l` and the user opens `Milch` without quantity
- **THEN** the wheel shows litres and rests at a faded `1`, and the heading shows no quantity

#### Scenario: Taking the suggestion
- **WHEN** the wheel of `Milch` rests at the suggested `1` and the user taps it
- **THEN** the quantity is `1 l`, the number is no longer faded, and the choice of units stays closed until the next tap on the center

#### Scenario: Turning from the suggestion
- **WHEN** the wheel of `Milch` rests at the suggested `1` and the user turns it one step up
- **THEN** the quantity is `1.5 l`

#### Scenario: Only looking
- **WHEN** the wheel of `Milch` rests at the suggested `1` and the user only chooses a category and closes the details
- **THEN** `Milch` has the new category and no quantity

#### Scenario: Back to no quantity
- **WHEN** the wheel of `Milch` rests at the suggested `1` and the user turns it to its first position
- **THEN** `Milch` has no quantity, and the wheel stays at its first position

#### Scenario: Suggestion for a screen reader
- **WHEN** a screen reader user focuses the wheel of `Milch` resting at the suggested `1`
- **THEN** the screen reader announces that there is no quantity and that `1 l` is suggested

#### Scenario: No suggestion for an item with a quantity
- **WHEN** `Milch` was mostly ticked off with `1 l` and the user opens `Milch` with the quantity `2 l`
- **THEN** the wheel rests at `2`, chosen and not faded

### Requirement: Most likely quantity
The most likely quantity of an item SHALL come from the tick-offs of its name, ignoring case, in the purchase history of the open list that recorded a quantity Kombu can read. A quantity's likelihood SHALL be the sum over its tick-offs, each counting half as much for every 30 days of its age; of equal likelihood, the one ticked off last SHALL win. Tick-offs without a readable quantity SHALL NOT count.

#### Scenario: Usual beats once
- **WHEN** `Milch` was ticked off with `1 l` four times in the last month and with `2 l` once yesterday
- **THEN** the most likely quantity of `Milch` is `1 l`

#### Scenario: Recent beats old
- **WHEN** `Mehl` was ticked off with `1 kg` twice half a year ago and with `500 g` twice in the last month
- **THEN** the most likely quantity of `Mehl` is `500 g`

#### Scenario: Without quantities
- **WHEN** `Brot` was always ticked off without quantity
- **THEN** `Brot` has no most likely quantity, and its wheel rests at its first position

### Requirement: Quantities in the purchase history
Each tick-off in the purchase history SHALL also record the item's quantity at the tick-off, or none. It SHALL stay on the device like the rest of the history. Tick-offs recorded before Kombu kept quantities SHALL take the quantity of their done item while it is still in the list, and none otherwise.

#### Scenario: Ticked off with a quantity
- **WHEN** the user ticks off `Milch` with the quantity `1 l`
- **THEN** the purchase history holds a tick-off of `Milch` with `1 l`

#### Scenario: Older tick-offs
- **WHEN** Kombu is updated, `Mehl` was ticked off with `1 kg` and is still done in the list, and `Zucker` was ticked off and has since been opened again
- **THEN** the history holds the tick-off of `Mehl` with `1 kg` and the earlier tick-off of `Zucker` without quantity
