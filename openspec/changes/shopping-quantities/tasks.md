# Tasks

## 1. Quantities in the pure modules (`ingredient-parser`, `caldav-client`)

- [x] 1.1 Add `ShoppingQuantity` and `ShoppingUnit` to `ingredient-parser` with `parse`, `toStored`, `fromInput`, `plus` and `chips` (design D1, D2), with KDoc for every public declaration. Verify with `ShoppingQuantityTest`:
  - round trips for every unit and for decimals;
  - the German and English inputs and the texts that stay the name from the test strategy;
  - every pair kind of `plus`, including 500 g plus 1 kg and package plus g;
  - the chips table.

  Keep the module at 90 % lines and 80 % branches.
- [x] 1.2 Add `VTodo.quantity` for `X-KOMBU-QUANTITY` (design D1), with KDoc. Verify in `caldav-client` tests:
  - setting, reading and clearing it, with unknown properties kept ("Quantity in its own property", "Clearing the quantity", "Unknown properties survive");
  - in `VTodoMergeTest`, that a quantity change merges with ticking off and that two quantity changes collide.

## 2. Data (`data`)

- [x] 2.1 Add the `quantity` column, `MIGRATION_3_4` with the backfill from the stored iCalendar text, and the exported schema `4.json` (design D3). Update the database section of `CONTRIBUTING.md` if the steps differ. Verify with a Robolectric migration test with rows with and without a quantity.
- [x] 2.2 Add `ShoppingItem.quantity`, `TaskEdit.SetQuantity`, and the optional quantity on `TaskRepository.create` (design D3). Verify setting, clearing, creating with a quantity, and the mapping in `items`.

## 3. Shopping list (`app`)

- [x] 3.1 Show the quantity in the item row (design D5), with the unit strings and plurals in English and German. Verify "Shown in the app language", "Same quantity in every language" and "Unknown quantity".
- [x] 3.2 Add the quantity chips to the item details and save them with the other details (design D4), with the string resources in English and German. Verify "Two packages", "A value without chip" and "Clearing", and that an unknown stored value stays.
- [x] 3.3 Read a quantity typed with the name, and offer to add to an existing item (design D6), with the action text in English and German. Verify:
  - "Several items in a row", "Quantity typed with the name" and "Text that is not a quantity";
  - "Already on the list", "Adding to the quantity", "One more" and "Quantities that do not add up".

  Every edit calls `afterLocalChange()`.
- [x] 3.4 Show the quantity in the conflict view (design D7). Verify "Quantity changed on both sides", and that "Renamed on both sides" and "Taking the server's" still pass. Check every changed screen in German, and that lint finds no hard-coded text or unused resource. Update the README's feature list.

## 4. Verification

- [ ] 4.1 Run `./gradlew build` and `openspec validate shopping-quantities --strict`, push, and confirm that CI is green.
- [x] 4.2 Check against a throwaway Nextcloud 31 with the Tasks app in Docker (design Test strategy). Write a task with `X-KOMBU-QUANTITY` with curl, rename it and tick it off in the Tasks web app, and check that the property is still there. Record the result without server details, and remove the container and its data.
  - Result (Nextcloud 31 with Tasks 0.18.1 in Docker, reached on localhost only; one throwaway account): a task written as Kombu writes it, with `SUMMARY:Butter`, a category and `X-KOMBU-QUANTITY:2 package`, was renamed in the Tasks web app's sidebar and ticked off in its list. Read back over CalDAV, it had the new summary, `STATUS:COMPLETED` with a completion time, the category, and `X-KOMBU-QUANTITY:2 package` unchanged.
  - The container, its volume, the image, the password file and the browser scripts were removed afterwards.
- [ ] 4.3 Install the debug build on the user's phone (only on their request) for the week of real shopping (shopping-list 4.3).

## Workflow follow-up

- Update the status doc after the change is implemented.
