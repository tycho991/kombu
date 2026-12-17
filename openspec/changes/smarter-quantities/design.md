# Design

## Context

- **The details.** `ItemDetailsEditor` (`app/.../ui/shopping/ItemDetailsEditor.kt`) holds the details while they are open. Its quantity changes only through three calls:
  - `slide(position)`;
  - `chooseUnit(unit)`, which keeps the number when it is a step of the new unit and otherwise clears it;
  - `type(text)`, which reads the text with `ShoppingQuantity.fromEntry` and builds on the state from before typing (`untypedQuantity`, `untypedUnit`, `untypedBetween`).

  `QuantitySection` draws the wheel. A tap on the resting center toggles the choice of units and the field.
- **The unit given in advance.** `presetUnit()` in `NewItems.kt` finds the unit the wheel starts with, and `ShoppingListScreen.Details` passes it to `ItemDetailsSheet`.
- **The purchase history.** It is the Room table `purchase` (`data/.../tasks/db/Purchases.kt`), which only the SQLite triggers on `tasks` fill. It has the columns `listId`, `name` and `boughtAt`, with a unique index over the three. `Purchase(name, boughtAt)` reaches the view model per open list, where `pastItems()` weights names with `likelihood()` (half per 30 days).
- **The quantity.** The database is at version 10. A task's quantity is the column `tasks.quantity`, the raw text of `X-KOMBU-QUANTITY`. Ticking off keeps it, and reopening by adding the name again replaces it (spec "Adding an item bought before").

## Goals / Non-Goals

**Goals:**

- Typing a number and converting units are pure functions in `ingredient-parser`, tested on the JVM.
- The suggestion is editor state, not a stored value: the stored item cannot change without a call that the user's action makes.
- The triggers record the quantity, as they record the name. No Kotlin code writes the history.

**Non-Goals:**

- No change to how the wheel turns, snaps or ticks.
- No change to the input field at the bottom of the list or to the sync.
- No new `X-KOMBU-*` property.

## Decisions

### D1 A number alone takes the wheel's unit

`ShoppingQuantity.fromEntry(text: String, unit: ShoppingUnit?)` is a new public overload in `ingredient-parser`, and the existing `fromEntry(text)` becomes `fromEntry(text, null)`. It parses as today. When the parsed line has no unit text (no `IngredientUnit`, not even `PIECE`) and `unit` is not `null`, the number becomes an amount in `unit`, subject to the checks for an amount (positive, at most three decimals). Otherwise the existing rules apply, so `2 Stück` stays a count and `1 kg` stays kilograms.

`ItemDetailsEditor.type()` passes `untypedUnit`, the unit from before typing. That way every key on the way to `750` reads in grams, even after an earlier key changed the wheel's unit.

Alternatives:
- Appending the unit's code to the text before parsing. The parser reads German and English unit words, not the codes `package` or `bunch` in every language.
- Using the wheel's current unit. A typed `1 kg` would then turn a following `1,5` into kilograms, depending on the keys on the way.

### D2 Converting between the metric units

`ShoppingQuantity.convertedTo(unit: ShoppingUnit?): ShoppingQuantity?` is new public API. It returns the same amount in `unit` for gram ↔ kilogram and millilitre ↔ litre, using the existing `METRIC` pairs. It returns `null` for every other pair and for a result with more than three decimals.

`chooseUnit()` tries `convertedTo` first, then the existing step rule. `between` becomes `betweenSteps(result, newUnit)`, so a converted `0.125 kg` gets its own position.

Alternative: converting in the app module. Rejected: the rule belongs to the quantity, `plus` already knows the metric pairs, and the parser module is where the tests on the JVM are cheap.

### D3 The history records the quantity

- **Column and triggers.** `purchase` gains a nullable column `quantity` (TEXT), and `PurchaseEntity` gains `quantity: String? = null`. The trigger statement inserts `NEW.quantity` next to `NEW.summary`. The unique index stays the same, so a tick-off seen twice keeps the quantity it was first seen with.
- **Migration 10 → 11.** It adds the column and fills it for existing rows:

  ```sql
  UPDATE purchase SET quantity = (SELECT t.quantity FROM tasks t WHERE t.listId = purchase.listId
    AND t.summary = purchase.name AND t.completed = 1 AND t.completedAt = purchase.boughtAt LIMIT 1)
  ```

  Then it drops and re-creates the triggers. The exported schema `11.json` is committed.
- **Reading.** `Purchase` gains `quantity: String?`, and `observeForList` returns it.

The quantity is stored as the raw text, so a value from a newer version that Kombu cannot read stays as it is and simply does not count (D4).

Alternative: reading quantities from done items in the lists. Rejected: reopening replaces the quantity, so the item that is bought most often forgets its quantity soonest.

### D4 The most likely quantity

`likelyQuantities(purchases, now, collator): Map<CollationKey, ShoppingQuantity>` in `NewItems.kt` works in four steps:

1. It groups the purchases by the collation key of the name.
2. Within each name, it reads each quantity with `ShoppingQuantity.parse` and drops the unreadable ones.
3. It groups by the parsed quantity (value and unit, so `1 l` and `1000 ml` count apart).
4. It weights each group with `likelihood(times, now)` and takes the highest. Of equal weight, it takes the one with the latest tick-off.

The view model computes it in the same `combine` as `pastItems()` and keeps it in the UI state. `Details` looks up the open item's name.

Alternatives:
- Counting tick-offs without quantity as a vote for "none". Rejected: every tick-off from before this change would vote "none" for months.
- Merging `1 l` with `1000 ml`. Rejected: the user chose a unit, and the wheel should show it.

### D5 The suggestion in the editor

- **The field.** `ItemDetailsEditor` gains `suggested: String?`, a stored form, and `open(item, unit, suggestion)` sets it only when `item.quantity` is `null`. With a suggestion, `between = betweenSteps(suggested, unit)`. `presetUnit()` takes the suggestion as a second source, after the item's own quantity and before a namesake (spec "Unit given in advance").
- **Showing it.** `suggesting` is true when `quantity == null && typed.isEmpty() && suggested != null`. While it is true, `position` is the suggestion's position, so the wheel rests there.
- **Choosing.**
  - `slide()` clears `suggested`. Turning to the first position therefore leaves the wheel there.
  - `chooseUnit()` drops `suggested`. The choice of units and the field open only with a tap on the center, and the first tap on a suggestion chooses it (D6), so a suggestion never meets a unit change or typed text in the UI. Dropping it keeps the editor from bringing back a suggestion in a unit the user has left.
  - `type()` leaves `suggested` alone, and `suggesting` is false while text is typed.
- **Saving.** `save` writes 11 entries. `restore` reads 9- and 10-entry saves as before, without a suggestion.

`values` never contains the suggestion, so `onSave(opened.values, editor.values)` cannot store it.

Alternative: setting the quantity and marking it as unconfirmed. Rejected: every other edit (category, name) would then have to know about the mark, and a missed case would store the suggestion silently.

### D6 Faded on the wheel, chosen by a tap

- **Faded.** `QuantityWheel` gains `faded: Boolean`. While it is true, the label at `position` is drawn with `onSurface` at 38 % alpha, the alpha Material uses for disabled content.
- **The tap.** In `QuantitySection`, `onCenterTap` calls `onEdit { it.slide(it.position) }` while the editor is suggesting, and otherwise toggles the choice of units as before. So the first tap on a suggestion chooses it, and the next opens the units.
- **Turning.** A turn ends in `onChoose`, which calls `slide()`. Turning to another position chooses that position. The wheel does not report a turn that comes to rest where it started, so the suggestion then stays a suggestion.
- **The screen reader.** It hears the new string `shopping_quantity_suggested` ("No quantity, suggested: %1$s" / "Keine Menge, Vorschlag: %1$s") as the state description. Its increase and decrease actions go through `onChoose`, as now.
- **Haptics.** Opening and the choosing tap do not move the wheel, so they give no tick, as the spec "Feedback of the wheel" asks.

## Risks / Trade-offs

- [Risk] A turn that comes back to the suggested number leaves it a suggestion. → The spec says that turning to another position chooses, and the tap is the way to take the suggestion itself. This is checked on the phone.
- [Risk] Tick-offs from before the update keep no quantity once their item has been reopened, so suggestions start sparse. → They grow with every tick-off. The user chose this trade-off over fixed defaults.
- [Risk] The migration re-creates the triggers, and a mistake there would stop the history. → `PurchaseHistoryTest` and a migration test from 10 to 11 check both the triggers and the backfill.
- [Trade-off] Typing `2` with the wheel in packages gives `2 package`, which most users expect. With the wheel in grams it gives `2 g`, which is what the issue asks for.

## Migration Plan

Room migration 10 → 11 on update (D3). No server data changes. Going back to an older build would need a destructive migration, which Kombu does not offer, as with every earlier schema change.

## Test strategy

- **ingredient-parser (JVM):**
  - `fromEntry` with a unit: a number alone, decimals, a typed unit wins, `Stück`, a count stays a count.
  - `convertedTo`: both directions, more than three decimals, unrelated units.
  - KDoc for both.
- **data (Robolectric):**
  - A tick-off records its quantity, and the second sighting of a tick-off keeps the first quantity.
  - Migration 10 → 11 fills the quantities of matching done items and leaves the others empty, and the re-created triggers record quantities.
- **app (JVM):**
  - `likelyQuantities`: the decay, ties, unreadable quantities, names ignoring case.
  - `ItemDetailsEditor`: open with a suggestion, slide, choose a unit with a suggestion and with a quantity, type and empty, save and restore with 9, 10 and 11 entries, `values` without the suggestion.
- **app (Robolectric Compose):**
  - The faded suggestion and the heading without quantity.
  - A tap chooses, and the next tap opens the units.
  - Closing without choosing stores nothing.
  - The state description for the screen reader.
  - A typed number in grams, and the conversion from grams to kilograms.
- **Device:** a check on the phone of the faded look, the tap and the turn.
- **Coverage:** each new branch has a JVM test, so the thresholds hold.
