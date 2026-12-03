# Tasks

## 1. Several edits in one write (`data`)

- [x] 1.1 Let `TaskRepository.change` take several `TaskEdit`s (`vararg`) and apply them in one transaction with one store and one rise of the change counter (design D1), with updated KDoc. Verify in `TaskRepositoryTest`:
  - a rename, new categories and a new quantity in one call give one stored version with all three, and the change counter rises once ("Several properties in one step");
  - the same call on an item in conflict, in a read-only list and in a gone list stores none of them and returns the refusal;
  - a call without edits writes nothing and returns `Done`;
  - the existing single-edit tests still pass.

## 2. Shopping list (`app`)

- [x] 2.1 Save the details with one `change` call (design D1). Update the rename test in `ItemDetailsAndConflictTest`, which now expects name, category and quantity in one stored change ("Name, category and quantity at once"), and keep "Giving a category", "Two packages" and "Clearing" green.
- [x] 2.2 Make the edit helper return the `EditResult`. Call `afterLocalChange()` only on `Done`, and turn a refusal into `ShoppingUiState.refused` with the item name and reason (design D2). `ItemAdder.add` returns its result, and `endDeletion` treats `NotFound` as done. Verify in a new Robolectric test `ShoppingRefusalsTest` on the `TestApp` dependencies. For `toggle`, `save`, `add` (new item and reuse), `endDuplicate` and `endDeletion`, each with an item in conflict, a read-only list, a gone list and a missing item where it applies, check:
  - `refused` and its reason;
  - the stored item unchanged;
  - no sync asked for;
  - for `endDeletion` with a missing item, no notice.

  The existing `ItemAdderTest` and shopping tests still pass.
- [x] 2.3 Show the refusal notice as a snackbar without an action, then clear it (design D3). Add the four strings in `values/` and `values-de/`. Verify in Compose tests in English and German that making `Milch` a conflict while its details are open and then saving shows the notice and keeps the name ("Conflict while editing"). Verify that a deletion whose item a sync already removed shows no notice ("Item deleted elsewhere"). Lint must find no hard-coded text or unused resource.

## 3. Verification

- [x] 3.1 Run `./gradlew build` and `openspec validate atomic-item-edits --strict`, push to `dev`, and confirm that CI is green.

## Workflow follow-up

- Run a code review at level high before the next dev release, and update the status doc.
- Archive the change after the user's approval.
