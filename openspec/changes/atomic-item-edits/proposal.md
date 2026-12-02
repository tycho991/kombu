# Proposal

## Why

Saving an item's details stores the name, the category and the quantity one after the other, in three separate writes, and every edit in the shopping list drops what the store answers. If a sync runs between the writes, it can upload a half-edited item. If a later write is refused, because a sync just turned the item into a conflict or found the list read-only or gone, the edit stays half applied, and the user is not told. That breaks R2, "no change is lost silently". The screen already blocks edits on read-only lists, so refusals only happen in a race with a sync. They are rare, but the household should not lose an edit without knowing.

## What Changes

- **One write for the details:** saving an item's details stores its name, category and quantity in one transaction. All of them are stored or none, and a sync sees the item either before or after the edit. `TaskRepository.change` accepts several edits for one task and applies them together.
- **Refused edits are pointed out:** the store refuses an edit when the item is in conflict, the list has become read-only, the list is gone from the account, or the item no longer exists. When it refuses any edit in the shopping list, the screen shows a short notice naming the reason. Nothing of the refused edit is stored. This covers saving details, ticking off, opening again, deleting (when the undo time ends), adding an item, reusing an item bought before, and adding a quantity to an item already on the list.
- **Sync only after a stored change:** the shopping list asks the sync to upload only when an edit was stored, not after a refusal.

Out of scope:

- Adding a recipe's ingredients from the recipe screen (`recipe-shopping`). It checks the list before it adds and reports how many ingredients went to the list. A race there is left for a later change.
- Keeping typed text after a refused add. The input field is cleared as today; the notice names the item, so the user can type it again.
- Retrying a refused edit automatically, or merging it into a conflict.
- Edits outside the shopping list (recipes, list management).

Fixed decisions and design rules this relies on:

- Shopping lists are shared CalDAV task lists (VTODO), edited offline and synced by `task-sync`, with at most one pending change per task.
- R2, no change is lost silently: an edit is either stored whole or refused with a notice.
- R5, no user-visible text in code: the notices are string resources in English and German.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `shopping-list`: saving details stores all fields together or none, and a refused edit is pointed out with its reason.
- `task-sync`: a new requirement: a change to several properties of a task is stored as one pending change, in one step.

## Impact

- **`data`:** `TaskRepository.change` takes several `TaskEdit`s and applies them in one transaction. Existing single-edit calls stay as they are.
- **`app`:** `ShoppingListViewModel` acts on every `EditResult`. `save` makes one call, and a refusal becomes a notice in the screen state. `ItemAdder.add` returns its result. `ShoppingListScreen` shows the notice as a snackbar. There are new string resources in English and German.
- **Tests:** a repository test for several edits in one transaction, ViewModel and Compose tests for each refusal reason, and the details test now expects one stored change.
- **No new dependency.** The quality gates stay as they are.
