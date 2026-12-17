# Proposal

## Why

In a store, the household walks the aisles in the same order every time, but the shopping list shows its categories in one general order that fits no store well. `store-detection` now knows which store the user is in and links stores to lists. This change uses that to learn each store's order of categories from the order in which items are ticked off there, and to sort the list in that order on the next visit. The maintainer decided on 2026-12-15:

- Kombu learns the order of **categories**, not of single items.
- It learns only in stores **linked** to the open list, and keeps what it learned on the store link in the shared list.
- When two phones learn at the same time, their observations are **merged automatically**, without a conflict screen.
- The order is **only learned**; there is no editor to arrange it by hand.

## What Changes

- **Learning the order.** When the user ticks off an item with a category while the store of the visit is linked to the open list, Kombu notes the category's place in this visit: how many other categories were ticked off before it. Only the first tick of a category in a visit counts.
- **Shared on the store link.** Kombu adds each observation to the store link of the open list, as a property per category with the number of visits and the sum of places. The link syncs like any task, so every member's phone sorts the same way.
- **Merged without conflicts.** When the learned order of a link changed on the device and on the server, the sync adds both sides' new observations instead of marking a conflict. Other properties of the link merge as before.
- **Sorting in the store.** While the store of the visit is linked to the open list and Kombu learned the place of at least two of its categories, the shopping list shows those categories first, by their average place, and the others after them in the usual order. The store line says that the list is sorted for the store.
- **Everything else as before.** Without a store, with "Not in a store", in a store not linked to the open list, or with store detection off, the list keeps the usual order.

Out of scope:

- **The order of items within a category**: they stay alphabetical.
- **Arranging the order by hand**, resetting it, or showing it as a list of aisles.
- **Learning in stores not linked to the open list**, or keeping observations only on the device.
- **Loyalty cards**: planned anew later, separately.
- **The "Done" section** and suggestions keep their order.

The change relies on:

- the fixed decisions: no own backend (the order lives on the store link in the household's CalDAV list), no Google Play Services;
- R1: other apps ignore the new property; the link stays a completed task named like the store;
- R2: no observation is lost when two phones learn at once; a collision of other properties still becomes a conflict;
- R4: nothing personal in the repository; tests use invented stores and categories;
- R5: the new text of the store line in `values/` and `values-de/`.

It needs no new library and changes no quality gate.

## Capabilities

### New Capabilities

- `store-order`: learning the order of categories per linked store from ticks, sharing it on the store link, and sorting the shopping list by it while the user is in that store.

### Modified Capabilities

- `shopping-list`: "Items grouped by category" gains the exception that a learned store order comes first while the user is in a linked store.
- `caldav-tasks`: a new requirement for the learned order on a store link (`X-KOMBU-STORE-AISLE`).
- `task-sync`: a new requirement that learned orders merge by adding observations instead of colliding.

## Impact

- **`caldav-client`**: reading and writing the learned order of a store link, and the additive merge of it in the per-property merge.
- **`data`**: adding an observation to the newest link of a store in a list, and a flow of the combined order of a store in a list.
- **`app`**:
  - the visit remembers the categories ticked off in it;
  - a tick in a linked store adds the observation;
  - the shopping list sorts its groups by the learned order;
  - the store line says when it does.
- **`sync`**: no new step; the merge takes the new rule through `caldav-client`.
- **Depends on** `store-detection` (store links, the visit, the store line), which is implemented on `dev` and waits for its device check.
