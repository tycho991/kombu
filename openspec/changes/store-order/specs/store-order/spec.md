## ADDED Requirements

### Requirement: Learning the order of a store
When the user ticks off an open item with a category while the store of the visit, detected or chosen, is linked to the open list, Kombu SHALL record the place of the item's first category in this visit: the number of other categories ticked off in this list during the visit before it. Only the first tick of a category in a visit SHALL count, and categories SHALL be compared ignoring case.

#### Scenario: A visit in a linked store
- **GIVEN** the user is in the store `Markt am Platz`, which is linked to the open list
- **WHEN** the user ticks off `Äpfel` in `Obst & Gemüse`, then `Birnen` in `Obst & Gemüse`, then `Käse` in `Kühlregal`, then `Erbsen` in `Tiefkühl`
- **THEN** Kombu records place 0 for `Obst & Gemüse`, place 1 for `Kühlregal` and place 2 for `Tiefkühl`

#### Scenario: Ticked off again
- **GIVEN** the user ticked off `Käse` in `Kühlregal` in this visit, opened it again, and ticked it off again
- **WHEN** Kombu records the visit
- **THEN** `Kühlregal` has one place from this visit, from the first tick

#### Scenario: Item without category
- **WHEN** the user ticks off `Batterien` without category in a linked store
- **THEN** Kombu records no place, and the next category ticked off keeps the place it would have had without `Batterien`

#### Scenario: A new visit
- **GIVEN** the user ticked off `Käse` in `Kühlregal` in a visit of a linked store
- **WHEN** the user leaves, comes back to the store later, and ticks off `Milch` in `Kühlregal` first
- **THEN** Kombu records place 0 for `Kühlregal` for the new visit

### Requirement: No learning without a linked store
Kombu SHALL NOT record places when store detection is off, when no store is detected or chosen, when the user said "Not in a store", when the store of the visit is not linked to the open list, or when the open list is read-only.

#### Scenario: Store not linked to the list
- **WHEN** the user ticks off items in a detected store that is not linked to the open list
- **THEN** Kombu records no places and changes no store link

#### Scenario: Not in a store
- **WHEN** the user said "Not in a store" and ticks off items
- **THEN** Kombu records no places

#### Scenario: Read-only list
- **WHEN** the user is in a store linked to a read-only list and ticks off items there
- **THEN** Kombu records no places and changes no store link

### Requirement: The learned order lives on the store link
Kombu SHALL add each recorded place to the store link of the store in the open list, as one more visit and the place added to the sum of that category, and upload it with the next sync. When the store is linked to the list more than once, Kombu SHALL add the place to the most recently linked one and read the order from all of them together. Recording a place SHALL work offline.

#### Scenario: Offline in the store
- **GIVEN** the device has no network in a linked store
- **WHEN** the user ticks off `Käse` in `Kühlregal` as the first category of the visit
- **THEN** the store link of the list holds one more visit of `Kühlregal` with place 0, and it is uploaded with the next sync

#### Scenario: Shared with the household
- **GIVEN** another member's phone learned the order of a store linked to the shared list, and the link was synced
- **WHEN** the user opens the list in that store
- **THEN** the list is sorted by the order the other member's phone learned

#### Scenario: Linked twice
- **GIVEN** two members linked the same store to the list offline, and both links were synced
- **WHEN** the user ticks off an item in that store
- **THEN** Kombu adds the place to the more recently linked of the two, and the order is read from both

### Requirement: Sorting the list in a store
While the store of the visit is linked to the open list and at least two categories of the open items have a learned place there, the shopping list SHALL show those categories first, ordered by their average place, and then the other groups in the usual order. Categories with the same average place SHALL keep the usual order among each other. Items within a category SHALL stay alphabetical.

#### Scenario: Sorted by the learned order
- **GIVEN** the store of the visit is linked to the open list, with the average places 0 for `Tiefkühl`, 1.5 for `Obst & Gemüse` and 3 for `Kühlregal`
- **WHEN** the list holds `Käse` in `Kühlregal`, `Äpfel` in `Obst & Gemüse`, `Erbsen` in `Tiefkühl`, `Brot` in `Bäcker` and `Batterien` without category
- **THEN** the items appear as `Erbsen`, `Äpfel`, `Käse`, `Brot`, `Batterien`, in this order

#### Scenario: Too little learned
- **GIVEN** only `Kühlregal` has a learned place in the store of the visit
- **WHEN** the user opens the linked list there
- **THEN** the list keeps the usual order

#### Scenario: Leaving the store
- **GIVEN** the list is sorted for a store
- **WHEN** Kombu no longer finds the user in that store, or the user chooses "Not in a store"
- **THEN** the list returns to the usual order

#### Scenario: Another list
- **WHEN** the user opens a list that is not linked to the store of the visit
- **THEN** that list keeps the usual order

### Requirement: Sorted for the store
While the shopping list is sorted by a learned order, the store line SHALL say so below the store's name. The "Done" section and the suggestions SHALL keep their order.

#### Scenario: Sorted list
- **WHEN** the list is sorted by the learned order of `Markt am Platz`
- **THEN** the store line shows `Markt am Platz` and below it that the list is sorted for this store

#### Scenario: Usual order
- **WHEN** the list is not sorted by a learned order
- **THEN** the store line does not say that it is sorted

### Requirement: Renaming a category keeps its learned place
When the user renames an own category of a list, Kombu SHALL move what the store links of that list learned about it to the new name, adding it to what they learned about the new name when the list already has that category. When the user removes an own category, Kombu SHALL drop what the store links of the list learned about it. The store links SHALL be uploaded with the next sync. Store links of other lists and links in conflict SHALL keep their learned order.

#### Scenario: Renamed category
- **GIVEN** the list learned `Kühlregal` at place 2 in `Markt am Platz`
- **WHEN** the user renames the category `Kühlregal` to `Molkerei`
- **THEN** the store link holds `Molkerei` at place 2 and no longer `Kühlregal`, and the list in that store sorts `Molkerei` there

#### Scenario: Removed category
- **WHEN** the user removes the category `Bäcker` from the list
- **THEN** the store links of the list no longer hold a learned place for `Bäcker`
