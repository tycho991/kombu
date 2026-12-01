# Proposal

## Why

The household writes how much it needs: `2 Milch`, `500 g Mehl`. A shopping item in Kombu today has only a name, so the quantity ends up in the name, and on the phone it has to be typed with the keyboard. The first week with the shopping list asked for a simple way to set a quantity by touch. Quantities also have to exist before the planned change "recipe ingredients to the shopping list", which has to add up quantities.

## What Changes

- **A quantity per item:** a count (`2`) or an amount with a unit (`500 g`, `1,5 l`, `1 Packung`). Kombu stores it in its own iCalendar property on the task (`X-KOMBU-QUANTITY`), not in the name, so the name stays clean for grouping, sorting and the duplicate check.
- **Shown in the list:** an item with a quantity shows it in front of its name, in the units and number format of the app language.
- **Set by touch in the details:** the item details get a quantity row with chips only: one chip per unit (piece, g, kg, ml, l, package, can, bunch) and the typical values of the chosen unit (for example 1 2 3 4 6, or 250 g 500 g 1 kg, or 0,5 l 1 l 1,5 l), plus "None" to clear it. A quantity that is not on the chips, typed or written elsewhere, is shown as an extra, selected chip, so it is never dropped.
- **Typed with the name:** `2 Milch` or `500g Mehl` in the input field adds `Milch` with the quantity 2, or `Mehl` with 500 g. The existing ingredient parser reads the quantity. Text it cannot read as a shopping quantity stays the name.
- **Adding what is already on the list:** instead of only pointing out the existing item, Kombu offers to add the quantity to it (`Milch` 1 becomes 2; 500 g plus 1 kg becomes 1,5 kg). For quantities that cannot be added up, such as 1 package and 500 g, it only points out the item, as today.
- **Conflicts:** the quantity is a property of its own, so the existing per-property merge treats it as its own unit. The conflict view also shows the quantity of both versions.
- **caldav-client:** `VTodo` reads and writes `X-KOMBU-QUANTITY` as text, and keeps it like every other property.
- **Room:** the `tasks` table gains a `quantity` column, extracted like the name and the categories (schema version 4).

Out of scope:

- A stepper, a number field or free values in the details; only the chips (the user's decision). Other values come from typing them with the name.
- Showing the quantity to other apps. Nextcloud Tasks and other clients show the name without the quantity; this was accepted.
- Converting between unrelated units (package and gram), ranges (`2–3`), and approximate quantities (`ca. 500 g`); such text stays part of the name.
- Recipe ingredients to the shopping list, suggestions and the catalog (later changes).

Fixed decisions and design rules this relies on:

- Shopping lists are shared CalDAV task lists (VTODO) through caldav-client.
- R1, Standard formats stay readable: the name stays a plain name, and an unknown property does not disturb other clients. The trade-off is that they do not see the quantity (see Out of scope).
- R2, No change is lost silently: the quantity is merged per property, and a collision becomes a conflict the user decides.
- R5, No user-visible text in code: unit names and the chip labels come from string resources in English and German, numbers from the locale. The stored value is language-neutral, so households with different app languages read the same quantity.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `shopping-list`: items get a quantity, shown in the list, set by chips in the details, typed with the name, raised when an item is added again, and shown in the conflict view.
- `caldav-tasks`: a task carries an optional quantity in `X-KOMBU-QUANTITY`.

## Impact

- **`ingredient-parser`** (pure Kotlin): a new `ShoppingQuantity` with the shopping units, reading the stored value, writing it, reading a quantity from typed text through `IngredientParser`, and adding up two quantities.
- **`caldav-client`:** `VTodo.quantity`.
- **`data`:** `quantity` column and migration 3 to 4, `ShoppingItem.quantity`, `TaskEdit.SetQuantity`, `TaskRepository.create` with an optional quantity.
- **`app`:** the item row, the quantity chips in `ItemDetailsSheet`, the input parsing and the "add to it" action in `ShoppingListViewModel`, the conflict view, and new string and plural resources in English and German.
- **No new dependency.** The quality gates stay as they are.
