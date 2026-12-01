# Design

## Context

See proposal.md for why. The state this design builds on:

- **`caldav-client`:**
  - `VTodo` wraps one ical4j VTODO, offers typed accessors (`summary`, `categories`, `location`, …) and keeps every other property as read.
  - `TaskMerge` merges per unit, where a unit is a property name, plus `COMPLETION` and `REST`. A new property is therefore merged as its own unit without any change to the merge.
- **`ingredient-parser`** (pure Kotlin): `IngredientParser.parse(line)` returns `IngredientLine.Measured` with an `Amount` of `Rational`s, an `approximate` flag, an `IngredientUnit` (or `null` for counts), the `unitText`, the `name`, the notes and the `quantityRange`. It reads German and English spellings. The app never shows a unit from the parser itself; it shows the text as written.
- **`data`:**
  - the `tasks` table holds the iCalendar text and extracted columns (`summary`, `categories`, `completed`, `completedAt`, `readable`); Room is at schema version 3;
  - `TaskRepository.change(localId, TaskEdit)` parses the shown version, applies the edit, and stores it with fresh extracted columns;
  - `ShoppingItem` is what the screen reads.
- **`app`:**
  - `ShoppingListViewModel.add` checks for duplicates with a primary-strength `Collator`, and the screen shows "… is already on the list" as a snackbar;
  - `ItemDetailsSheet` edits the name and category and saves on close;
  - `TaskConflictViewModel` parses the versions once and shows name, category and done.

## Goals / Non-Goals

**Goals:**

- Setting a quantity takes two taps in the details and no keyboard.
- The stored value is the same for every app language, so a household with mixed languages reads the same quantity.
- All rules about quantities (reading typed text, the stored form, adding up) live in one pure Kotlin type with JVM tests.

**Non-Goals:**

- Unit conversion beyond gram and kilogram, and millilitre and litre.
- Quantities in the name for other apps (proposal, Out of scope).

## Decisions

### D1 Stored form: `X-KOMBU-QUANTITY` with a neutral value

The quantity is one property on the VTODO, `X-KOMBU-QUANTITY`, with the value `<number>` for a count or `<number> <code>` for an amount:

- the number is a decimal with `.` and without trailing zeros, for example `2`, `0.5` or `1.5`;
- the codes are `g`, `kg`, `ml`, `l`, `package`, `can` and `bunch`.

`VTodo.quantity: String?` reads and writes the raw text, and `null` removes the property. Kombu parses the text in `ShoppingQuantity.parse`; a value it cannot read stays as it is and is shown as written (spec "Unknown quantity").

Alternatives considered:

- The quantity in SUMMARY (`2 Milch`), so that other apps see it. The user chose a separate property, so that the name stays clean.
- The enum names of `IngredientUnit` as codes (`GRAM`). This would tie the stored data to a Kotlin enum. Short codes are stable and readable in the raw iCalendar text.
- Property parameters (`X-KOMBU-QUANTITY;UNIT=g:500`). This is more structure than one value needs, and a parameter is easier to lose in other clients than the value.

### D2 `ShoppingQuantity` in `ingredient-parser`

A new public type in `ingredient-parser`:

```kotlin
public data class ShoppingQuantity(val value: Rational, val unit: ShoppingUnit?)   // unit null = count
public enum class ShoppingUnit { GRAM, KILOGRAM, MILLILITER, LITER, PACKAGE, CAN, BUNCH }
```

It offers these operations:

- **`parse(stored)` and `toStored()`:** the form of D1. `toStored()` writes at most three decimals.
- **`fromInput(text): Pair<ShoppingQuantity?, String>`:** reads a quantity in front of the name with `IngredientParser`. It accepts:
  - a single value, neither a range nor approximate;
  - `PIECE` or no unit as a count, which must be whole and from 1 to 99;
  - `GRAM`, `KILOGRAM`, `MILLILITER`, `LITER`, `PACKAGE` (also from `PACKET`), `CAN` and `BUNCH` as amounts, with a value above 0 and at most three decimals.

  The name is the original text after the quantity and the unit, trimmed, so notes such as `(Type 405)` stay. Anything else, or an empty name, gives no quantity and the whole text as name.
- **`plus(other): ShoppingQuantity?`:** adds two counts, or two amounts in the same unit. It also adds g and kg, or ml and l, as one kind: the sum is in kg or l when one of them is, or when it reaches 1000 g or ml, and in g or ml otherwise. Any other pair gives `null`. For adding, an item without quantity counts as a count of 1.
- **`chips(unit)`:** the typical values of D4 for each unit, so the app and the tests share them.

It lives in `ingredient-parser`, because it builds on the parser's `Rational` and `IngredientParser`, and the planned change "recipe ingredients to the shopping list" turns parsed ingredient lines into shopping quantities there. A new module for one type was considered and rejected.

### D3 Data: a `quantity` column and migration 3 to 4

- `tasks` gains `quantity TEXT` (nullable), extracted from the shown version like `summary`.
- `MIGRATION_3_4` adds the column and fills it for the existing rows: it reads each row's shown iCalendar text (local version, else base) with `VTodo.parse` and stores its `quantity`. Without this step, tasks that another member's newer Kombu already wrote with a quantity would show none until they change on the server again, because pull skips unchanged ETags.
- `ShoppingItem` gains `quantity: String?`, the raw stored text; the screen parses it.
- `TaskEdit.SetQuantity(value: String?)` sets or clears it.
- `TaskRepository.create(listId, summary, categories, quantity)` gains an optional quantity.

### D4 The chips in the details

The quantity row sits between the name and the category, as two rows of `FilterChip`s in a `FlowRow`:

- **Units:** piece, g, kg, ml, l, package, can and bunch. The selected chip is the item's unit, or piece without a quantity. Choosing a unit changes only the offered values.
- **Values of the selected unit:**

  | Unit | Values |
  |---|---|
  | piece, package, can, bunch | 1 2 3 4 5 6 10 12 |
  | g | 100 125 200 250 500 750 |
  | kg | 0.5 1 1.5 2 2.5 5 |
  | ml | 100 200 250 500 750 |
  | l | 0.5 1 1.5 2 3 6 |

  They are followed by "None". When the item's quantity is not among the values, it is shown first as an extra, selected chip (spec "A value without chip").

Choosing a value selects it. The sheet saves on close or with "Done" as today: `save(item, name, category, quantity)` sends `TaskEdit.SetQuantity` only when the stored text changes. An unknown stored value (D1) leaves the row with no chip selected, and it stays unless the user chooses one.

Alternative considered: a stepper or a number field. The user chose chips only.

### D5 Showing a quantity

The item row shows the quantity in front of the name as a small label in the secondary color (`labelLarge`), with the name as before. The row keeps its compact 48 dp. Formatting lives in the app, because it needs resources:

- the number uses `Amount.format(locale, QuantityStyle.DECIMAL)`, so German shows `1,5`;
- g, kg, ml and l are string resources (`shopping_unit_g` …);
- package, can and bunch are plural resources (`2 Packungen`, `1 Dose`, `3 Bund`); a value that is not whole uses the "other" form;
- a count is the number alone.

Grouping, sorting and the duplicate check use the name only, as before.

### D6 Typing and adding to an existing item

`ShoppingListViewModel.add(text)` calls `ShoppingQuantity.fromInput` and checks the name for duplicates as before:

- **New name:** `create(listId, name, quantity = typed?.toStored())`.
- **Duplicate:** the state gains `addable: ShoppingQuantity?`, the sum of the existing quantity and the typed one (each counts as 1 when missing), or `null` when `plus` gives `null`. The snackbar "… is already on the list" gets the action "Add %s", with the typed quantity, or 1. The action sends `TaskEdit.SetQuantity(sum.toStored())`. Without `addable`, the snackbar stays as it is today.

### D7 Conflict view

`ItemVersion` gains the formatted quantity, and the view shows it as a line of each version card. The merge needs no change (Context): one side's quantity change merges with the other side's ticking off or rename, and two different quantity changes collide and become a conflict.

## Offline behaviour and failure modes

- Everything in this change is local: setting, typing and adding up quantities works without network and becomes a pending change like any other edit.
- A client that drops unknown properties when it edits a task would lose the quantity on the server. Kombu would then download the task without it, as for any other server change. Task 4.2 checks that the Nextcloud Tasks web app keeps the property.
- An unreadable stored quantity never blocks the item: it is shown as written and kept (D1).

## Test strategy

- **`ingredient-parser` (JVM, 90 % / 80 %), `ShoppingQuantityTest`:**
  - `parse` and `toStored` round trips for every unit and for decimals;
  - `fromInput` for German and English input: `500g Mehl`, `2 Äpfel`, `3 Stück Kiwi`, `1 Pck. Hefe`, `0,5 l Milch`, `2 cans tomatoes`;
  - `fromInput` for text that stays the name: ranges, `ca.`, a count above 99, `1/3 l`, a quantity without name, a unit that is not a shopping unit (`2 EL Öl`);
  - `plus` for every pair kind, including 500 g plus 1 kg and package plus g;
  - the chips table.
- **`caldav-client` (JVM):**
  - `VTodo.quantity` set, read, cleared, and kept beside unknown properties;
  - `VTodoMergeTest`: a quantity change against ticking off merges, and two quantity changes collide.
- **`data` (Robolectric, 80 % / 70 %):**
  - `MIGRATION_3_4` with rows with and without a quantity in their iCalendar text, with the exported schema `4.json`;
  - `create` with a quantity, `SetQuantity` setting and clearing, and `items` mapping the column.
- **`app` (Robolectric with Compose, 70 %):** one test per spec scenario of shopping-list:
  - the row in English and German;
  - the chips: two packages, a value without chip, clearing;
  - typing a quantity, text that is not one, adding to an existing item, quantities that do not add up;
  - the conflict view with both quantities.
- **Throwaway Nextcloud (manual, task 4.2):** in Docker, without an emulator. Write a task with `X-KOMBU-QUANTITY` with curl, rename and tick it off in the Nextcloud Tasks web app, and check that the property survives. Then remove the container.
- **Phone (by the user):** part of the week of real shopping (shopping-list 4.3).

## Risks / Trade-offs

- [Other apps do not show the quantity] → Accepted by the user. The name stays correct, and an item still makes sense without its quantity.
- [A client drops `X-KOMBU-QUANTITY` when it edits a task] → Checked for the Nextcloud Tasks web app in task 4.2. Other clients may lose it; Kombu then shows the item without quantity and loses nothing else.
- [A name that starts with a number, such as `4711 Echt Kölnisch Wasser`] → Counts above 99 stay part of the name. A smaller number, such as `7 Zwerge DVD`, becomes a count; the user can clear it and rename the item in the details.
- [Values without chip can only be typed] → The extra chip keeps them, and typing `300 g Mehl` sets one. A stepper can come later if the chips turn out too coarse.
- [The migration parses every task once] → A household list has tens to hundreds of tasks; parsing them during the migration takes well under a second.

## Migration Plan

- Room 3 to 4 runs on the first start after the update (D3) and needs no network.
- An older Kombu keeps `X-KOMBU-QUANTITY` as an unknown property when it edits a task, so a household where not everyone has updated loses no quantities. The older version only does not show them.
- Rollback: an older APK cannot open schema 4. Downgrading needs reinstalling, as for every schema change.
