## MODIFIED Requirements

### Requirement: Items grouped by category
The shopping list SHALL show the open items of the list, grouped by their first category, and alphabetically within a group, ignoring case. Catalog groups SHALL come first in the catalog's order, then other categories alphabetically, then items without category as one group; a learned store order goes before all (spec `store-order`). Groups SHALL have no header. The list SHALL update as soon as the local copy changes, also through a sync.

#### Scenario: Groups
- **WHEN** the list holds `Milch` and `Joghurt` with the category `Kühlregal`, `Brot` with `Bäcker`, and `Batterien` without category
- **THEN** the list shows `Joghurt` and `Milch` with the symbol of `Kühlregal`, then `Brot` with the letter `B` of `Bäcker`, then `Batterien` with the neutral symbol, and no group name is shown as a header

#### Scenario: Store order
- **WHEN** the list holds `Erbsen` in `Tiefkühl`, `Äpfel` in `Obst & Gemüse` and `Käse` in `Kühlregal`
- **THEN** the items appear as `Äpfel`, `Käse`, `Erbsen`, in this order

#### Scenario: Learned order of the store
- **GIVEN** the user is in a store linked to the list whose learned order puts `Tiefkühl` before `Obst & Gemüse` and `Kühlregal`
- **WHEN** the list holds `Erbsen` in `Tiefkühl`, `Äpfel` in `Obst & Gemüse` and `Käse` in `Kühlregal`
- **THEN** `Erbsen` appears first

#### Scenario: Item added elsewhere
- **WHEN** a sync downloads an item that another member added while the list is open
- **THEN** the item appears in its group without any action by the user
