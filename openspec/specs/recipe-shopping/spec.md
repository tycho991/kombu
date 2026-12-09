# recipe-shopping Specification

## Purpose

Putting the ingredients of a recipe on a shared shopping list: choosing them in the recipe view, scaled to the servings shown, with quantities that make sense for shopping, without water and with pantry staples left to the user, and without silently changing what is already on the list.

## Requirements

### Requirement: Adding from the recipe view
The recipe view SHALL offer to add the recipe's ingredients to a shopping list when the recipe has at least one ingredient line. The action SHALL open a sheet that lists the ingredients for the servings the view shows, and names those servings when the recipe states them. This SHALL work without network.

#### Scenario: Opening the sheet
- **WHEN** a recipe for 4 servings is shown at 6 servings and the user chooses to add it to the shopping list
- **THEN** a sheet opens for 6 servings and lists the recipe's ingredients

#### Scenario: Recipe without ingredients
- **WHEN** a recipe has no ingredient lines
- **THEN** the recipe view does not offer to add it to the shopping list

### Requirement: Rows of the sheet
The sheet SHALL show one row per ingredient, with its name and the quantity it is added with. Headings, lines without a name and water SHALL NOT be shown. Ingredients with the same name, ignoring case, SHALL form one row: their quantities added up when all of them have one and they add up, and otherwise without a quantity. Every row SHALL be selected except pantry staples.

#### Scenario: Rows for a dough
- **WHEN** a recipe has the lines `Für den Teig:`, `200 g Mehl`, `250 ml lauwarmes Wasser`, `1 Prise Salz` and `50 g Mehl, zum Bestäuben`
- **THEN** the sheet shows `Mehl` with 250 g, selected, and `Salz` without quantity, not selected, and no row for the heading or for the water

#### Scenario: Same name, quantities that do not add up
- **WHEN** a recipe has the lines `100 g Butter` and `2 EL Butter`
- **THEN** the sheet shows one row `Butter` without quantity

### Requirement: Choosing the list
The sheet SHALL let the user choose among the chosen shopping lists the account may write, with the list opened last preset, or else the first of them. Adding SHALL make the chosen list the one opened last. Without a writable list, the sheet SHALL say so and SHALL NOT offer to add.

#### Scenario: Another list
- **WHEN** the lists `Einkauf` and `Drogerie` are chosen, `Einkauf` was opened last, and the user picks `Drogerie` in the sheet and adds
- **THEN** the ingredients go to `Drogerie`, and the shopping list opens `Drogerie` next time

#### Scenario: Only a read-only list
- **WHEN** the only chosen list may only be read
- **THEN** the sheet says that there is no list to add to and offers no add action

### Requirement: Ingredients already on the list
The sheet SHALL mark a row whose name is open on the chosen list, ignoring case, with that item's quantity, if any. Adding SHALL give such an item the sum of both quantities when both have one and they add up, and SHALL leave it unchanged otherwise. Adding SHALL NOT create a second open item of that name.

#### Scenario: Flour adds up
- **WHEN** `Mehl` with 500 g is open on the chosen list and the user adds a recipe with `250 g Mehl`
- **THEN** the sheet marks `Mehl` as already on the list with 500 g, and afterwards the list holds one `Mehl` with 750 g

#### Scenario: Nothing to add up
- **WHEN** `Olivenöl` without quantity is open and the user adds a recipe with `2 EL Olivenöl`
- **THEN** `Olivenöl` stays open without quantity, and the list holds no second `Olivenöl`

### Requirement: Ingredients new to the list
Adding SHALL put every selected row that is not open on the chosen list on it, with the row's quantity or none. A row whose name equals a done item of that list, ignoring case, SHALL open that item again, the one ticked off last, as typing the name does. Any other row SHALL become a new item with the category that typing the name would give it. Rows that are not selected SHALL NOT be added.

#### Scenario: Bought before
- **WHEN** `Zwiebeln` in `Obst & Gemüse` was ticked off last week and the user adds a recipe with `3 Zwiebeln`
- **THEN** `Zwiebeln` is open again in `Obst & Gemüse` with the quantity 3

#### Scenario: Deselected
- **WHEN** the user deselects `Eier` in the sheet and adds
- **THEN** the list does not get `Eier`

### Requirement: After adding
After adding, Kombu SHALL close the sheet and say how many ingredients went to which list, offering to open that list. The changes SHALL be stored at once and uploaded with the next sync.

#### Scenario: Message
- **WHEN** the user adds five ingredients to `Einkauf`
- **THEN** a message says that five ingredients were put on `Einkauf`, and choosing to open it shows the shopping list `Einkauf`

#### Scenario: Offline
- **WHEN** the device has no network and the user adds a recipe's ingredients
- **THEN** the items are on the list at once and are uploaded once the network is back

### Requirement: Adding planned meals
The plan SHALL offer to put the ingredients of the planned recipes of a period on a shopping list. The user SHALL choose the first and the last day within the synced period, with today and the last day of the shown week preset. The action SHALL open the sheet of this capability for the meals with a recipe on the device in that period. This SHALL work without network.

#### Scenario: Shopping for the rest of the week
- **WHEN** on a Wednesday the plan holds `Linsensuppe` on Thursday and `Pfannkuchen` on Saturday, and the user adds the planned meals
- **THEN** the sheet lists the ingredients of both recipes for the days from Wednesday to Sunday

#### Scenario: No planned recipe
- **WHEN** the chosen period holds only meals without recipe
- **THEN** Kombu says that the period has no planned recipe and opens no sheet

### Requirement: Rows for planned meals
For planned meals, the sheet SHALL scale each recipe's ingredients to its meal's servings, or leave them unscaled when the recipe or the meal states none, and then form its rows by the rules of the sheet over all those ingredients. It SHALL name the meals it includes and those it leaves out because they have no recipe or their recipe is not on the device.

#### Scenario: Two meals with flour
- **WHEN** `Pfannkuchen` for 2 servings with `200 g Mehl` is planned for 4 servings and `Brot` with `500 g Mehl` without servings is planned too
- **THEN** the sheet shows one row `Mehl` with 900 g

#### Scenario: Free text left out
- **WHEN** the period holds `Linsensuppe` and the free-text meal `Reste`
- **THEN** the sheet lists the ingredients of `Linsensuppe` and says that `Reste` has no recipe
