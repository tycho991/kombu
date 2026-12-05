# shopping-list Specification

## Purpose

Lets the household use its shared CalDAV task lists as shopping lists in Kombu, also without network: choosing lists, adding, ticking off and editing items grouped by category, seeing what was bought recently, and deciding conflicts when two people changed the same item.

## Requirements

### Requirement: Areas of the app
When the user is signed in, Kombu SHALL show a navigation bar with the areas "Recipes", "Plan" and "Shopping". The bar SHALL be a short bar, at most 64 dp high, not counting the system navigation area below it. Each area SHALL show its symbol with its name below it, and the open area SHALL be marked. Kombu SHALL open the area the user used last, and the recipes on the first start. Screens inside an area, such as a recipe, the editor or the cooking mode, SHALL hide the bar.

#### Scenario: Back to the shopping list
- **WHEN** the user last used the shopping list and starts Kombu again
- **THEN** Kombu opens on the shopping list

#### Scenario: Back to the plan
- **WHEN** the user last used the plan and starts Kombu again
- **THEN** Kombu opens on the plan

#### Scenario: Cooking without the bar
- **WHEN** the user opens a recipe and starts the cooking mode
- **THEN** the navigation bar is not shown until the user returns to the recipe list

#### Scenario: A short bar
- **WHEN** the shopping list is open
- **THEN** the navigation bar is at most 64 dp high, shows "Recipes", "Plan" and "Shopping" each with its symbol and name, and marks "Shopping"

### Requirement: Managing lists
Kombu SHALL offer a screen to manage the lists it uses. It SHALL show the account's task lists from the server with their name and color, whether they are shared by another account, and whether the account may only read them. The user SHALL be able to choose a list, to create a new one by name, and to stop using a chosen list. Without network, the screen SHALL say that the lists cannot be loaded, and SHALL still show the chosen lists and let the user stop using them.

#### Scenario: Choosing a shared list
- **WHEN** the user opens "Manage lists" and chooses the list `Einkauf` shared by another account
- **THEN** `Einkauf` appears in the title menu of the shopping list and its items are downloaded

#### Scenario: Creating a list
- **WHEN** the user creates the list `Drogerie`
- **THEN** the list exists in Nextcloud, Kombu uses it, and the shopping list shows it

#### Scenario: Managing offline
- **WHEN** the user opens "Manage lists" without network
- **THEN** Kombu says that the account's lists cannot be loaded and still shows the chosen lists

### Requirement: Stopping to use a list asks first
When the user stops using a list that has pending changes or conflicts, Kombu SHALL say how many and remove the list only after the user confirms. Otherwise it SHALL remove the list from the device at once. The list in Nextcloud SHALL stay unchanged.

#### Scenario: List with pending changes
- **WHEN** the user stops using a list with two changes not yet uploaded
- **THEN** Kombu asks for confirmation and says that two changes will be lost; cancelling keeps the list

### Requirement: Switching lists
The title of the shopping list SHALL name the open list and open a menu with every chosen list and "Manage lists". Kombu SHALL remember the list opened last. Without a chosen list, the shopping list SHALL say so and offer to choose or create one.

#### Scenario: Two lists
- **WHEN** the user has chosen `Einkauf` and `Drogerie`, opens `Drogerie` and starts Kombu again
- **THEN** the shopping list shows `Drogerie`, and the title menu offers `Einkauf`

#### Scenario: No list yet
- **WHEN** the user opens the shopping list before choosing any list
- **THEN** Kombu explains that no list is chosen and offers "Manage lists"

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

### Requirement: Choosing a suggestion
Tapping a suggestion SHALL add it as if its name had been typed, with a quantity typed in front of the name, and SHALL empty the field for the next item.

#### Scenario: With a quantity
- **WHEN** the user types `2 mi` and taps the suggestion `Milch`
- **THEN** the list holds `Milch` with the quantity 2, and the field is empty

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

### Requirement: Ticking off
Tapping an item's checkbox SHALL tick it off at once, also without network, and move it into a collapsible section "Done" below the open items. The section SHALL show the items ticked off in the last 24 hours, the latest first, and SHALL start expanded; the user can collapse it. Tapping a done item's checkbox SHALL open it again. Older done items SHALL NOT be shown; they stay on the server as history.

#### Scenario: In the supermarket
- **WHEN** the device has no network and the user ticks off `Milch`
- **THEN** `Milch` leaves the open items at once and is in "Done"

#### Scenario: Ticked off by mistake
- **WHEN** the user taps the checkbox of `Milch` in "Done"
- **THEN** `Milch` is open again in its group

#### Scenario: Last week's shopping
- **WHEN** an item was ticked off two days ago
- **THEN** it is not shown in "Done"

### Requirement: Editing and deleting items
Tapping an item SHALL open its details, where the user can rename it, set or clear its category and its quantity, and delete it. For the category, Kombu SHALL offer the categories used in the list and accept a new one. Saving the details SHALL store the name, the category and the quantity together: either all of the changes are stored or none of them, and a sync SHALL never upload the item with only part of them. Deleting SHALL ask for no confirmation but offer to undo for a few seconds.

#### Scenario: Giving a category
- **WHEN** the user opens `Batterien` and chooses the new category `Drogerie`
- **THEN** `Batterien` moves into the group `Drogerie`

#### Scenario: Deleting with undo
- **WHEN** the user deletes `Brot` and taps "Undo" right away
- **THEN** `Brot` is in the list again and nothing is deleted on the server

#### Scenario: Name, category and quantity at once
- **WHEN** the user opens `Milch`, renames it to `Hafermilch`, clears its category and sets the quantity `2`
- **THEN** `Hafermilch` with the quantity 2 and without a category is stored as one change, and the next sync uploads all three changes together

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

### Requirement: Read-only and gone lists
For a list the account may only read, the shopping list SHALL say so and SHALL NOT offer to add, tick off, edit or delete items. For a list that is no longer among the account's lists, it SHALL say so and offer to stop using it. Items whose change the server refused because the list is read-only SHALL be marked as not uploaded.

#### Scenario: Shared read-only
- **WHEN** the user opens a list shared read-only
- **THEN** the items are shown, the input field and the checkboxes are not available, and a notice says that the list can only be read

#### Scenario: List no longer shared
- **WHEN** the owner stops sharing the open list
- **THEN** after the next sync the shopping list says that the list is gone and offers to stop using it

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

### Requirement: Refused edits are pointed out
When Kombu cannot store an edit from the shopping list because the item is in conflict, the list can now only be read, the list is gone from the account, or the item no longer exists, the shopping list SHALL show a short notice that names the item and the reason. Nothing of the refused edit SHALL be stored, and the list SHALL show the item as it is stored. Deleting an item that no longer exists SHALL count as done, without a notice.

#### Scenario: Conflict while editing
- **WHEN** the user has the details of `Milch` open, a sync turns `Milch` into a conflict, and the user saves a new name
- **THEN** a notice says that `Milch` was not saved because it has a conflict, the item keeps its name, and nothing is uploaded for this edit

#### Scenario: List became read-only
- **WHEN** a sync finds that the open list can now only be read, just before the user ticks off `Brot`
- **THEN** a notice says that the change was not saved because the list can only be read, and `Brot` stays open

#### Scenario: Item deleted elsewhere
- **WHEN** another member deletes `Eier`, a sync removes it, and then the user's undo time for deleting `Eier` ends
- **THEN** no notice of a refused edit is shown for an item that is gone in both places

#### Scenario: Item gone while its details are open
- **WHEN** a sync removes `Käse`, deleted by another member, while the user has its details open, and the user then saves a new quantity
- **THEN** a notice says that `Käse` was not saved because it no longer exists

### Requirement: Every shopping edit can be refused
The notice for a refused edit SHALL appear for saving the details, ticking off, opening again, deleting once the undo time is over, adding an item, reusing an item bought before, and adding a quantity to an item already on the list.

#### Scenario: Adding to a list that became read-only
- **WHEN** a sync finds that the open list can now only be read, just as the user adds `Butter`
- **THEN** a notice says that `Butter` was not saved because the list can only be read, and `Butter` is not on the list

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

### Requirement: Adding an item
The shopping list SHALL offer an input field to add an item by name. After adding, the field SHALL be empty and ready for the next item. Leading and trailing spaces SHALL be removed, and an empty name SHALL add nothing. A name that equals an open item of the list, ignoring case, SHALL NOT be added again; Kombu SHALL point out the existing item instead. Adding SHALL work without network.

#### Scenario: Several items in a row
- **WHEN** the user types `Milch`, confirms, types `Brot` and confirms
- **THEN** both items are in the list and the field is ready for the next item

#### Scenario: Already on the list
- **WHEN** `Milch` is open in the list and the user adds `milch`
- **THEN** no second item is added and Kombu points out `Milch`

### Requirement: Input field at the bottom
On a list the user may change, the input field SHALL sit at the bottom of the screen, directly above the navigation bar, and the title SHALL stay at the top. While the keyboard is open, the field SHALL sit directly above it, and the items SHALL stay scrollable to the end.

#### Scenario: Field at the bottom
- **WHEN** the user opens a list they may change
- **THEN** the input field is shown below the items, directly above the navigation bar, and the title stays at the top

#### Scenario: Above the keyboard
- **WHEN** the user taps into the input field and the keyboard opens
- **THEN** the field is shown directly above the keyboard, and the items above it can still be scrolled to the end and "Done"

### Requirement: Purchase history
Kombu SHALL keep on the device a purchase history of every list it uses: each time an item of the list is ticked off, its name and the time of the tick-off. It SHALL record the tick-offs made on the device and those a sync downloads, and SHALL count a tick-off once when it sees it twice. When a list is first downloaded, and when this history is introduced, every done item SHALL count once, with its last tick-off. The history SHALL NOT be uploaded. Tick-offs older than one year SHALL be forgotten, and the history of a list SHALL be deleted when the user stops using the list.

#### Scenario: Own and household tick-offs
- **WHEN** the user ticks off `Milch`, and a sync downloads that another member ticked off `Brot`
- **THEN** the history of the list holds one tick-off of `Milch` and one of `Brot`

#### Scenario: Counted once
- **WHEN** the user ticks off `Milch` and the next sync downloads that same tick-off from the server
- **THEN** the history holds one tick-off of `Milch`, not two

#### Scenario: Bought again
- **WHEN** `Milch` was ticked off last week, the user adds `milch` again, which opens the done item again, and ticks it off today
- **THEN** the history holds two tick-offs of `Milch`

### Requirement: Most likely items
When the input field is focused and empty, Kombu SHALL suggest up to eight names from the purchase history of the open list, the most likely first. A name's likelihood SHALL be the sum over its tick-offs, each counting half as much for every 30 days of its age, with names compared ignoring case. Of equal likelihood, the one ticked off last SHALL come first. Names open in the list SHALL NOT be suggested.

#### Scenario: Often beats once
- **WHEN** `Milch` was ticked off six times in the last six weeks, `Brot` once yesterday, and the user taps into the empty field
- **THEN** the suggestions are `Milch` and then `Brot`

#### Scenario: Open items are left out
- **WHEN** `Milch` is open in the list and was often ticked off before
- **THEN** `Milch` is not among the suggestions for the empty field

### Requirement: Matching suggestions
From the first letter in the input field, Kombu SHALL suggest up to eight names whose start, or the start of one of their words, equals the typed name, ignoring case. Names from the purchase history of the open list SHALL come first, the most likely first, then catalog items of the app language, alphabetically; for a catalog item, the first of its spellings that matches. Names open in the list SHALL NOT be suggested, and each name SHALL appear once. A quantity typed in front of the name SHALL NOT count for the match. Suggestions SHALL work without network.

#### Scenario: History first
- **WHEN** `Milch` was ticked off often, `Mehl` once, and the user types `m`
- **THEN** the suggestions start with `Milch` and `Mehl`, followed by catalog items such as `Mais` and `Mango`

#### Scenario: Open items are not suggested
- **WHEN** `Milch` is open in the list and the user types `mi`
- **THEN** `Milch` is not among the suggestions

#### Scenario: A word of the name
- **WHEN** `Griechischer Joghurt` was ticked off and the user types `jo`
- **THEN** `Griechischer Joghurt` is suggested

### Requirement: Suggestions above the field
The suggestions SHALL be shown as a list directly above the input field, one name per row with the symbol of the category the item would get. They SHALL be shown only while the field is focused, and SHALL disappear when it loses focus. When they do not fit above the keyboard, the list SHALL scroll. Screen readers SHALL announce the list as suggestions.

#### Scenario: Tapping into the field
- **WHEN** the user taps into the empty field and `Milch` with the category `Kühlregal` was bought before
- **THEN** a list directly above the field shows `Milch` with the symbol of the cold shelf

#### Scenario: Leaving the field
- **WHEN** the suggestions are shown and the user closes the keyboard and taps an item
- **THEN** the suggestions disappear
