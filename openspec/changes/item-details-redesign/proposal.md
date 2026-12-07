# Proposal

## Why

Editing an item takes too long. Today the item details stack a name field, two rows of quantity chips, a category text field with a dropdown and a "Delete"/"Done" row. Setting a category needs typing or scrolling a dropdown, quantity chips only offer six values per unit, and categories cannot be renamed or cleaned up at all. The household wants an editor where one tap picks a category and one swipe sets a quantity, as in the shopping app Kombu replaces, without copying its look (R6). The layout was agreed on with a clickable mockup.

## What Changes

- **New layout of the item details** (bottom sheet, always fully open):
  - the name field, with a delete button beside it; deleting stays without confirmation and with undo;
  - the quantity as a slider with a unit chip at its right end;
  - the category as a grid of round symbols;
  - no "Done" button: closing the sheet (swipe, back, tap outside) stores all changes together, as today.
- **Quantity slider** (replaces the quantity chips; **BREAKING**: the requirement "Setting a quantity by touch" is removed):
  - steps per unit that grow roughly logarithmically and hit common package sizes (for example 0.33 l, 0.7 l, 330 ml); the leftmost position means no quantity;
  - the chosen quantity is shown above the slider, at the end of the "Quantity" heading, in the app language;
  - a value that is not a step (for example 0.4 l, or one written by another app) stays unchanged until the user moves the slider.
- **Unit chip**: shows only the unit, spelled out ("Litre", "Packages"). Tapping it opens the unit choice and a free entry field for any quantity Kombu can read, such as `0,7 l` or `3 Dosen`.
- **Unit given in advance**: the unit of the item's quantity, else that of an item with the same name in the chosen lists, else a count.
- **Category grid**:
  - the thirteen catalog groups with their symbols and colors, then the household's own categories as letter circles, then "…" for a new category and a gear for managing categories;
  - the chosen category is ringed and its name shown at the end of the "Category" heading; tapping it again clears the category.
- **Managing categories** (gear), a new screen per list:
  - rename an own category of the household, which changes it on every item of the list that has it;
  - remove an own category from every item of the list, after a confirmation;
  - hide catalog groups from the grid on this device; items keep their group.
- Renaming and removing are bulk edits: each item becomes its own pending change. Items in conflict keep their category, and Kombu says how many were left out (R2).

### Out of scope

- changing the order of the groups in the list (needs a shared place to store it; a later change);
- renaming, recoloring or adding catalog groups, and choosing symbols for own categories;
- a setting to edit quantity and unit separately, and the hint box of the reference app;
- converting a quantity when the unit changes (1.5 l does not become 1500 ml);
- the recipe-to-shopping sheet and the input bar, which keep their behavior.

### Fixed decisions and design rules relied on

- Shopping lists are shared CalDAV task lists (VTODO); categories stay VTODO `CATEGORIES` and quantities keep their stored form, so other clients read them as before (R1).
- Bulk rename and remove never lose a change: conflicting items are left out and named, and removing asks first (R2).
- All new texts, unit names and number formats come from resources in English and German (R5).
- Own symbols, colors and wording; the reference app is a functional model only (R6).
- No new dependency: the slider, chips and grid are Material 3 components already in use.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `shopping-list`: the item details get a new layout (new requirement "Layout of the item details"; "Editing and deleting items" gets new scenarios), the quantity is set with a slider, a unit chip and a free entry field instead of chips ("Setting a quantity by touch" is removed and replaced), and new requirements cover the category grid, the unit given in advance and managing the categories of a list.

## Impact

- `ingredient-parser`: `ShoppingQuantity` gets slider steps per unit and a parser for a quantity typed on its own; the chip values go away. Pure Kotlin, unit-tested.
- `data`: `TaskRepository` gets bulk rename and remove of a category for one list, in one transaction; `ShoppingPreferences` stores the groups hidden on this device.
- `app`: `ItemDetailsSheet` is rewritten; `QuantityChips` is replaced by a quantity slider; new category grid and category management screen with navigation; `ShoppingListViewModel` exposes own categories, hidden groups and the unit given in advance.
- String resources in `values/` and `values-de/`.
- No change to the sync, the stored formats or the server.
