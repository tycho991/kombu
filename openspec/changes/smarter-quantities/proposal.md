# Proposal

## Why

Issue #7 from the phone: setting a quantity in the item details still takes more work than it should. A plain number typed in the field becomes a count even when the wheel shows grams. Switching from grams to kilograms throws the quantity away instead of converting it. And the wheel of an item without quantity always starts at "no quantity", so the usual litre of milk or 500 g of flour is a long swipe away every time.

## What Changes

- **A number without unit takes the wheel's unit.** In the field for a typed quantity, a number typed without a unit becomes an amount in the unit the wheel shows. For example, `750` with the wheel in grams becomes `750 g`, and `1,5` with the wheel in kilograms becomes `1.5 kg`. With a count the existing rule stays.
- **Grams and kilograms, millilitres and litres convert.** Choosing kilograms for `500 g` gives `0.5 kg`, and choosing millilitres for `0.33 l` gives `330 ml`.
  - A result that is no step gets its own position between the steps.
  - A result with more than three decimals is cleared, as today.
  - Every other change of unit keeps today's rule: the number stays if it is a step of the new unit, otherwise the quantity is cleared.
- **The wheel suggests the most likely quantity.** When an item without quantity opens, the wheel rests at the quantity the household most likely buys of it, shown faded as a suggestion.
  - The heading still says that there is no quantity.
  - A tap on the suggested number chooses it, and so does turning the wheel. Closing the details without touching the wheel stores no quantity.
  - The suggestion's unit is also the unit given in advance.
- **The purchase history keeps the quantity.** From now on, each tick-off in the purchase history also records the item's quantity, so that Kombu can tell the most likely quantity.
  - Like the rest of the history, the quantity stays on the device.
  - On the first start, tick-offs whose done item is still in the list get that item's quantity.

Out of scope:
- Converting between other units, such as packages and grams.
- Suggesting a quantity for an item that already has one, and setting a quantity without a user action.
- Quantities in the input field at the bottom of the list.
- Learning quantities from other lists or from other devices' histories.
- Changing the wheel's steps.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `shopping-list`:
  - "Purchase history" now records the quantity of each tick-off.
  - "The unit and typed quantities" takes the wheel's unit for a typed number without unit, and converts between gram and kilogram and between millilitre and litre.
  - "Unit given in advance" takes the unit of the suggested quantity first.
  - A new requirement "Suggested quantity" covers the wheel resting at the most likely quantity.

## Impact

- **ingredient-parser:** reading a typed quantity with the wheel's unit as default, and converting between the metric units of `ShoppingQuantity`. Both are new public API with KDoc and tests.
- **data:**
  - The `purchase` table gains a nullable `quantity` column.
  - Room migration 10 → 11 adds the column, fills it from matching done items and re-creates the purchase triggers so that they record the quantity.
  - `Purchase` carries the quantity.
- **app:**
  - The item details editor gets a suggested quantity, faded on the wheel, and a tap on the suggested number chooses it.
  - The view model finds the most likely quantity per name from the open list's purchases.
  - The preset unit takes the suggestion's unit first.
  - New strings in English and German for the screen reader.
- **Design rules:**
  - R1: nothing new is written to CalDAV; the quantity stays `X-KOMBU-QUANTITY`.
  - R2: no stored value changes without a user action.
  - R5: all new text comes from string resources.
- No new dependencies. No quality gate is loosened.
