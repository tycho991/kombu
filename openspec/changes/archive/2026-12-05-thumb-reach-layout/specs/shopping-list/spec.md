## ADDED Requirements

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

## MODIFIED Requirements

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

## REMOVED Requirements

### Requirement: Adding items
**Reason**: Split in two: the behavior of adding stays unchanged as "Adding an item", and the position of the field, which moves from the top to the bottom, becomes "Input field at the bottom".
**Migration**: None needed; no data changes.

### Requirement: Suggestions while typing
**Reason**: Replaced by "Matching suggestions", which ranks the household's items by how often they were bought instead of when, and by "Suggestions above the field", which shows them as a list above the field at the bottom instead of chips below a field at the top.
**Migration**: None needed. The purchase history starts with the last tick-off of every done item, so the suggestions are useful from the first start after the update.

### Requirement: Recently bought
**Reason**: Replaced by "Most likely items", which ranks by how often an item was bought, a recent purchase weighing more, instead of by the last purchase alone.
**Migration**: None needed; see "Purchase history" for the start of the history.
