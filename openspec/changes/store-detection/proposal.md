# Proposal

## Why

The household shops at a few stores again and again, but Kombu does not know where it is used: opening the right list at the store and noting where an item was bought are done by hand or not at all. Store detection has been planned since the start (decision D17 of the planning spec, open points O20–O22). On 2026-12-15 the maintainer decided:

- what the store is for: the loyalty card, the store's order, the store on each item, and opening the matching list;
- how it is detected: only while Kombu is open;
- where stores come from: OpenStreetMap;
- that store data is shared in the household through Nextcloud.

This first change detects the store and uses it for the list and the items. `store-order` builds on it. Loyalty cards will be planned anew later.

## What Changes

- **Store detection.** While Kombu is in the foreground and store detection is on, Kombu reads the device's position with Android's own location service. It finds the store the user is in from two sources: the stores linked to the household's lists, and shops near the position in OpenStreetMap. Kombu uses no background location, keeps no record of positions and stores no position on the device. Since 2026-12-16 it keeps the shops it loaded for 30 days on the device, until detection is turned off (design D11).
- **OpenStreetMap lookup.** Kombu asks an Overpass server for shops near a rounded position (a grid cell of about 1 km), never the exact one. Before the first lookup, Kombu names the server and asks the user to agree. The server address can be changed in the settings; the default is the public Overpass instance of the OpenStreetMap community. Shops found this way are shown with "© OpenStreetMap contributors".
- **The store in the shopping list.** The shopping list shows the detected store at its top. A tap opens a sheet where the user can:
  - choose another store nearby;
  - say "not in a store" for this visit;
  - link the store to the open list, or remove the link.
- **Stores linked to a list.** A link is a helper task in the shared list. It carries the store's OpenStreetMap identity, name and position. It syncs, and its conflicts are detected like any other task of the list, so every member sees the same links. Kombu does not show it as an item, in the history or as a suggestion. Linked stores are detected without network.
- **Opening the matching list.** When Kombu starts or comes back to the foreground in a store linked to a list, it opens that list, once per visit. It does this only when no editor, sheet or detail screen is open, and says so in a message. Afterwards the user can leave the list freely.
- **The store on an item.** Ticking off an item while a store is detected or chosen records the store on the item: its name in `LOCATION`, its position in `GEO` and its identity in `X-KOMBU-STORE`. Opening the item again removes the store.
- **Turning it on.**
  - Store detection is off until the user turns it on, either in the settings (section "App") or from a one-time hint in the shopping list.
  - Turning it on asks for agreement to the lookup, then for the precise location permission.
  - With only approximate location, Kombu does not detect a store, but the user can still choose one.

Out of scope:

- **Sorting the list by the store's aisles** and learning that order from ticks: change `store-order`. It will keep its data on the same store link.
- **Loyalty cards**: a later change, planned anew. It can key a card by the same store identity.
- **Background location, geofences and notifications** when entering a store, decided against in O21: detection only runs while Kombu is open.
- **Stores created by hand without OpenStreetMap**, and editing store names.
- **Prices, statistics** and suggestions per store.

The change relies on:

- the fixed decisions: Android only, no own backend (links live in the household's CalDAV list), no Google Play Services (only `android.location.LocationManager`);
- R1: other apps see a link as a completed task named like the store, and items keep standard `LOCATION` and `GEO`;
- R2: links and item changes sync with the usual conflict detection;
- R4: no store, position or personal server in the repository; the default Overpass address is a public community service;
- R5: all new words in `values/` and `values-de/`.

It needs no new library. The new pure Kotlin module `osm-client` uses OkHttp and kotlinx.serialization, which Kombu already uses (Apache-2.0, compatible with GPL-3.0-or-later). OpenStreetMap data is under the ODbL, which asks for the attribution shown in the sheet. No quality gate changes.

## Capabilities

### New Capabilities

- `store-detection`: covers:
  - turning store detection on, with the agreement and the permission;
  - finding the store from the position, linked stores and OpenStreetMap;
  - the store in the shopping list and its sheet;
  - links between stores and lists;
  - opening the matching list;
  - recording the store on ticked items;
  - the privacy limits.

### Modified Capabilities

- `caldav-tasks`: the store identity of a task (`X-KOMBU-STORE`) and the store link entry with its radius (`X-KOMBU-STORE-RADIUS`), read and written like the other Kombu properties.

## Impact

- **New module `osm-client`** (pure Kotlin): builds the Overpass query for a grid cell, parses the JSON answer into store candidates, and matches a position to a store. Tested with fixtures and MockWebServer.
- **`caldav-client`**: properties for the store identity and the store link entry on `VTodo`.
- **`data`**:
  - a new task kind `STORE` (store links), left out of items, history and suggestions;
  - ticking off with a store, and removing it on reopening;
  - repository functions to link and unlink;
  - preferences for the switch, the agreement, the server and the hint.
- **`app`**:
  - the location source over `LocationManager`;
  - the store detector, which runs while the app is in the foreground;
  - the store line and sheet in the shopping list, the hint, the settings entries, and opening the matching list;
  - the permissions `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`.
- **Network**: requests to the Overpass server only while detection is on and only for shops near a rounded position.
