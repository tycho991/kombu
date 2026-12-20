## ADDED Requirements

### Requirement: Turning store detection on
Store detection SHALL be off until the user turns it on. The section "App" of the settings SHALL offer a switch "Store detection" with one line on what it does. Turning it on SHALL first ask the user to agree that Kombu sends a rounded position to the OpenStreetMap server it names by its host, and then ask for the precise location permission. Declining the agreement SHALL leave the switch off.

#### Scenario: Turning it on
- **WHEN** the user turns on "Store detection", agrees to the lookup at `overpass.example.org` and grants precise location
- **THEN** the switch is on and Kombu detects stores while it is open

#### Scenario: Not agreed
- **WHEN** the user turns on "Store detection" and cancels the question about the lookup
- **THEN** the switch stays off and Kombu asks for no permission

### Requirement: Without precise location
When the precise location is not granted, the switch SHALL stay on, the settings SHALL say that Kombu can only detect a store with precise location, and the user SHALL still be able to choose a store by hand.

#### Scenario: Only approximate location
- **WHEN** the user agrees but grants only approximate location
- **THEN** the switch is on, the settings say that a store is only detected with precise location, and the shopping list offers to choose a store

### Requirement: Turning store detection off
Turning the switch off SHALL stop every use of the location at once and SHALL keep the links of stores to lists.

#### Scenario: Turned off
- **WHEN** the user turns the switch off
- **THEN** Kombu reads no position any more, and the stores linked to lists stay linked

### Requirement: Hint in the shopping list
While store detection is off and the user has not answered the hint, the shopping list SHALL show, above the items, a hint that Kombu can detect the store, with "Turn on" and "No thanks". "Turn on" SHALL start the same steps as the switch in the settings. Both answers SHALL hide the hint for good on this device.

#### Scenario: First open
- **WHEN** store detection is off and the user opens the shopping list for the first time after this change
- **THEN** the hint with "Turn on" and "No thanks" is shown above the items

#### Scenario: No thanks
- **WHEN** the user taps "No thanks"
- **THEN** the hint is gone and does not come back after a restart, and the switch in the settings stays off

### Requirement: OpenStreetMap server
The settings SHALL show, under the switch, the address of the server Kombu asks for shops, and SHALL let the user change it. The default SHALL be the public Overpass server of the OpenStreetMap community. Kombu SHALL accept only an `https` address. Changing the address SHALL ask for the agreement again before the next lookup. Shops loaded from the previous server SHALL no longer be used.

#### Scenario: Own server
- **WHEN** the user sets the address `https://overpass.example.org/api/interpreter` and agrees
- **THEN** the next lookup goes to that server and to no other

#### Scenario: Shops of the previous server
- **GIVEN** Kombu loaded the shops around the position from the public server
- **WHEN** the user sets another address, agrees, and stays at the same place
- **THEN** Kombu asks the new server about that place and shows only shops it knows from there or linked stores

#### Scenario: Not https
- **WHEN** the user enters an address that starts with `http://`
- **THEN** Kombu keeps the previous address and says that the address must start with `https://`

### Requirement: Agreeing again after a new server
While store detection is on and the user has not agreed to the current server, Kombu SHALL ask no server and SHALL ask for the agreement whenever the settings or the shopping list show. Cancelling the question SHALL turn store detection off.

#### Scenario: Question left open
- **WHEN** store detection is on, the user sets another address and leaves Kombu before answering the question
- **THEN** Kombu asks no server, and the question comes again when the user opens the shopping list or the settings

### Requirement: Position only while Kombu is open
Kombu SHALL read the device position only while store detection is on, the precise location is granted and Kombu is in the foreground: when Kombu starts or comes back to the foreground, and while the shopping list is shown, at most once a minute. It SHALL NOT read the position in the background. It SHALL use only the location service of Android and SHALL NOT need Google Play Services.

#### Scenario: In the background
- **WHEN** Kombu is in the background with store detection on
- **THEN** it reads no position

#### Scenario: Shopping list open
- **WHEN** the shopping list stays open for five minutes
- **THEN** Kombu reads the position at most five times

### Requirement: No positions are kept
Kombu SHALL NOT keep the device's positions: not on the device, not in a list, and not in a report. The only positions it writes SHALL be the centers of stores. Kombu MAY keep on the device the shops it loaded for the cells around a position, each cell for at most 30 days and outside any backup; it SHALL delete them when store detection is turned off.

#### Scenario: Nothing kept
- **WHEN** Kombu has detected a store and the user ticks off an item there
- **THEN** the item carries the store's position and name, and no device position is stored anywhere

#### Scenario: Shops deleted on turning off
- **GIVEN** Kombu keeps the shops it loaded around places the user has been
- **WHEN** the user turns store detection off, also while a lookup is still running, and leaves the settings at once
- **THEN** Kombu deletes those shops from the device, asks the server nothing more, and the running lookup keeps nothing

### Requirement: Finding the store
Kombu SHALL compare the position with the stores it knows: the stores linked to any shopping list of the device and the shops found in OpenStreetMap near the position. Stores linked to a list SHALL be found without network.

#### Scenario: In a linked store
- **WHEN** the position is 30 m from the center of a store linked to a list, with a radius of 60 m and an accuracy of 20 m, and there is no network
- **THEN** that store is detected

### Requirement: Matching a position to a store
A store SHALL match when the distance from the position to the store's center is at most the store's radius plus the position's accuracy, the accuracy counting at most 50 m. A position less accurate than 100 m SHALL NOT match any store. Of several matching stores, the one with the nearest center SHALL be the detected store.

#### Scenario: Two stores close together
- **WHEN** two shops both match and one center is 20 m away and the other 45 m
- **THEN** the shop 20 m away is detected

#### Scenario: Inaccurate position
- **WHEN** the position has an accuracy of 150 m
- **THEN** no store is detected

### Requirement: Asking OpenStreetMap for shops
To find shops, Kombu SHALL ask the OpenStreetMap server for shops in the grid cell of about 1 km that holds the position and the cells around it, sending only the cells' rounded bounds and never the position itself. It SHALL ask for shops where people buy everyday goods, such as supermarkets, convenience stores, drugstores, bakeries, butchers, greengrocers, beverage stores and hardware stores.

#### Scenario: Rounded cell
- **WHEN** Kombu looks up shops for a position
- **THEN** the request names the bounds of grid cells and not the position

### Requirement: Limits of the lookup
Kombu SHALL ask about a cell at most once in 30 days, keeping the answer on the device as "No positions are kept" allows. After a failed lookup it SHALL ask about that cell at most once every five minutes. When the server cannot be reached or refuses, Kombu SHALL go on with the linked stores and the shops it already loaded for the cells around the position, and SHALL say in the store sheet that nearby shops could not be loaded.

#### Scenario: Once per cell
- **WHEN** the shopping list stays open for ten minutes in the same place
- **THEN** Kombu has asked the server about that place once

#### Scenario: Known place after a restart
- **GIVEN** Kombu loaded the shops around a supermarket last week
- **WHEN** the user opens Kombu there again after the phone restarted, and the server is down
- **THEN** Kombu detects the supermarket without asking the server

#### Scenario: Walking into a cell that cannot be loaded
- **GIVEN** Kombu loaded the shops around a position, and the user walks into the next cell
- **WHEN** the server does not answer about the new cell and the user is in a shop loaded before
- **THEN** the shop is detected, and the store sheet says that nearby shops could not be loaded

#### Scenario: Server down
- **WHEN** the server does not answer and the position is in a linked store
- **THEN** the linked store is detected, and the store sheet says that nearby shops could not be loaded

### Requirement: A linked store before the lookup
The store line SHALL show a linked store without waiting for a lookup of shops. Its list SHALL open on arrival only once the shops around the position are known or could not be loaded. Until then, ticking an item off SHALL record no store and teach no order, and the list SHALL NOT be sorted by the store's learned order, unless the user chose the store.

#### Scenario: Slow server
- **GIVEN** the shops around a linked store were never loaded
- **WHEN** the user opens Kombu in that store and the server takes a minute to answer
- **THEN** the store line shows the store at once, and its list opens when the answer arrives

#### Scenario: Shop next door
- **GIVEN** a bakery 40 m from a linked market, and the shops around them were never loaded
- **WHEN** the user opens Kombu in the bakery
- **THEN** the market's list does not open, and the store line shows the bakery once the shops are loaded

#### Scenario: Tick while loading
- **GIVEN** the store line shows a linked store while the shops around are still loading
- **WHEN** the user ticks off an item
- **THEN** the item records no store, the store learns no place, and the list keeps its usual order until the shops are loaded

### Requirement: Trying a busy server again
When the server is busy, because it asks to wait or answers `502`, `503` or `504`, or does not answer in time, Kombu SHALL try the lookup again at most twice, after a growing pause, or after the wait the server asks for when that is at most 30 seconds. Other errors SHALL NOT be tried again.

#### Scenario: Busy server
- **WHEN** the server answers the first lookup with `502` and the next with the shops
- **THEN** Kombu shows the nearby shops and does not say that they could not be loaded

#### Scenario: Long wait asked
- **WHEN** the server answers `429` and asks to wait ten minutes
- **THEN** Kombu does not try again and says that nearby shops could not be loaded

### Requirement: Names of shops
A shop's name SHALL be its OpenStreetMap name, else its brand, and its address SHALL be its street and house number when known. Shops without a name and without a brand SHALL be left out.

#### Scenario: Brand only
- **WHEN** a shop in OpenStreetMap has the brand `Kette` and no name
- **THEN** Kombu shows it as `Kette`

#### Scenario: Neither
- **WHEN** a shop has neither name nor brand
- **THEN** Kombu does not list it

### Requirement: The store in the shopping list
While store detection is on, the shopping list SHALL show a line at its top: the name and address of the store of the visit, marked when it is linked to the open list, or "Choose store" when there is none. A tap on the line SHALL open the store sheet. With store detection off, the line SHALL NOT be shown.

#### Scenario: Detected
- **WHEN** Kombu detects the shop `Markt am Platz` at `Hauptstraße 1`
- **THEN** the top of the shopping list reads `Markt am Platz` with `Hauptstraße 1`

#### Scenario: No store
- **WHEN** store detection is on and no store is detected
- **THEN** the line reads "Choose store"

### Requirement: The store sheet
The store sheet SHALL list the stores near the last position, linked stores first, then by distance, and mark the store of the visit. It SHALL offer "Not in a store", and to link the store of the visit to the open list or to remove the link. It SHALL show "© OpenStreetMap contributors" when it lists shops from OpenStreetMap.

#### Scenario: Order
- **WHEN** the store `Markt am Platz` is linked to the open list and the shops `Bäckerei Korn` 40 m and `Getränke Eck` 80 m away are found
- **THEN** the sheet lists `Markt am Platz`, `Bäckerei Korn` and `Getränke Eck` in this order, with "© OpenStreetMap contributors"

### Requirement: The store of a visit
Choosing a store in the sheet SHALL make it the store of the visit. "Not in a store" SHALL clear the store of the visit, so that ticks record no store and no list is opened. A visit SHALL end when a new position matches another store or no store, and when Kombu read no position for an hour; a choice or "Not in a store" SHALL hold until then. A lookup of shops that ends after the user chose a store or "Not in a store" SHALL NOT end the visit, since it belongs to the position the user answered.

#### Scenario: Correcting the store
- **WHEN** Kombu detected `Bäckerei Korn` and the user chooses `Markt am Platz` in the sheet
- **THEN** the line shows `Markt am Platz`, and items ticked off now record `Markt am Platz`

#### Scenario: Not in a store
- **WHEN** the user chooses "Not in a store" while a store is detected
- **THEN** the line reads "Choose store", and items ticked off record no store

#### Scenario: Choosing while the shops load
- **GIVEN** the shops around the position are still loading
- **WHEN** the user chooses `Markt am Platz` in the sheet, and the lookup then finds `Bäckerei Korn` nearer
- **THEN** the line keeps `Markt am Platz`, and items ticked off record `Markt am Platz`

#### Scenario: The next day
- **GIVEN** Kombu opened `Wocheneinkauf` for `Markt am Platz` and then stayed in the background without reading a position
- **WHEN** the user opens Kombu in `Markt am Platz` again the next day
- **THEN** a new visit starts: Kombu opens `Wocheneinkauf` again, and the store learns the places of that day

#### Scenario: Leaving
- **WHEN** the user chose "Not in a store" and a later position matches no store
- **THEN** the visit ends, and the next store detected is shown again

### Requirement: Linking a store to a list
Linking SHALL add to the open list a store link: a completed task whose summary is the store's name, with the store's identity, center, radius and address. Linking SHALL work without network and sync like any change of the list. Removing the link SHALL delete every link of that store in the open list, and several links of the same store in one list SHALL count as one.

#### Scenario: Link
- **WHEN** the user links `Markt am Platz` to the list `Wocheneinkauf` without network
- **THEN** the list holds a store link for `Markt am Platz`, and the next sync uploads it

#### Scenario: Shared with the household
- **WHEN** another member's phone syncs `Wocheneinkauf` after the link
- **THEN** that phone knows `Markt am Platz` as a linked store and detects it without network

#### Scenario: Readable elsewhere
- **WHEN** a member opens `Wocheneinkauf` in Nextcloud Tasks
- **THEN** the link is a completed task named `Markt am Platz`

### Requirement: Links in a read-only list
A list the account may only read SHALL show its links and SHALL NOT offer to link or unlink.

#### Scenario: Read-only list
- **WHEN** the account may only read the open list
- **THEN** the sheet shows whether the store is linked and offers neither linking nor removing

### Requirement: Store links are not items
Kombu SHALL NOT show store links as items, SHALL NOT count them in the purchase history, in suggestions or in the item counts of categories, and SHALL NOT change them when it renames or removes a category or reopens an item by name.

#### Scenario: Not in the list
- **WHEN** the list `Wocheneinkauf` holds a store link `Markt am Platz` and the user types `Markt`
- **THEN** no suggestion is `Markt am Platz`, and the list shows no item `Markt am Platz`

### Requirement: Opening the list of a linked store
When Kombu starts or comes back to the foreground and detects a store linked to a shopping list, it SHALL open that list in the area "Shopping" and say so in a message naming the store and the list. It SHALL do this once per visit. A store detected while Kombu stays in the foreground SHALL NOT open a list.

#### Scenario: Arriving
- **WHEN** the user opens Kombu on the recipe list inside `Markt am Platz`, which is linked to `Wocheneinkauf`
- **THEN** Kombu shows the shopping list `Wocheneinkauf` and the message that it was opened for `Markt am Platz`

#### Scenario: Once per visit
- **WHEN** Kombu opened `Wocheneinkauf` for `Markt am Platz`, the user went to the recipes and Kombu comes back to the foreground in the same store
- **THEN** Kombu stays on the recipes

### Requirement: Opening only on a quiet screen
Kombu SHALL open the list of a linked store only when the user is on the top screen of an area, with no editor, sheet, dialog or other screen above it.

#### Scenario: Editing
- **WHEN** Kombu comes back to the foreground in a linked store while the recipe editor is open
- **THEN** the editor stays open and no list is opened

#### Scenario: Sheet open
- **WHEN** Kombu comes back to the foreground in a linked store while the item details of `Milch` are open
- **THEN** the item details stay open and no list is opened

### Requirement: Which list opens
When a store is linked to several lists, Kombu SHALL open the open list if it is one of them, else the list linked most recently.

#### Scenario: Two lists
- **WHEN** `Markt am Platz` is linked to `Wocheneinkauf` and later to `Party`, and the open list is `Drogerie`
- **THEN** Kombu opens `Party`

#### Scenario: Open list linked
- **WHEN** `Markt am Platz` is linked to `Wocheneinkauf` and `Party`, and the open list is `Wocheneinkauf`
- **THEN** Kombu opens `Wocheneinkauf`

### Requirement: The store on ticked items
Ticking off an item of the shopping list while the visit has a store SHALL record the store on the item: its name and address as location, its center as position, and its identity. Ticking off without a store SHALL record none. An item with a location or position that another app wrote SHALL keep them and record no store. Opening an item again, by ticking it again or by adding its name again, SHALL remove the store from it.

#### Scenario: Ticked in a store
- **WHEN** `Markt am Platz` is the store of the visit and the user ticks off `Milch`
- **THEN** `Milch` has the location `Markt am Platz, Hauptstraße 1`, the store's center as position and the store's identity

#### Scenario: Location of another app
- **WHEN** `Brötchen` has the location `Bäckerei` from another app and the user ticks it off in `Markt am Platz`, then taps it again
- **THEN** `Brötchen` still has the location `Bäckerei` and no store

#### Scenario: Bought again
- **WHEN** the user adds `Milch` again after it was ticked off in `Markt am Platz`
- **THEN** `Milch` is open and has no location, position or store

#### Scenario: Ticked by mistake
- **WHEN** the user ticks off `Brot` in a store and taps it again
- **THEN** `Brot` is open and has no store
