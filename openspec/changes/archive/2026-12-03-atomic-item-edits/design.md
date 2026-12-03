# Design

## Context

See proposal.md for why. The state this design builds on:

- **`data`:** `TaskRepository.change(localId, edit)` runs in one Room transaction. It checks the task and its list, parses the shown version, applies one `TaskEdit`, stores the new iCalendar text with fresh extracted columns, and raises the change counter. `create` and `delete` work the same way. Each returns an `EditResult`: `Done`, `ReadOnly`, `ListGone`, `InConflict` or `NotFound`. When a refused edit returns, nothing has changed.
- **`sync`:** a task sync run reads a task's pending version when it uploads it. A run that sees the change counter grow during the run runs again, so an edit stored during a run is uploaded in the same sync (design D4 of task-sync).
- **`app`:**
  - every edit in `ShoppingListViewModel` goes through a private helper `edit(sync) { … }`, which drops the result and always calls `sync.afterLocalChange()`;
  - `save` calls `change` up to three times, once each for `Rename`, `SetCategories` and `SetQuantity`;
  - `ItemAdder.add` puts a name on the list by `create`, or by `change(… Reuse …)` for an item bought before, and returns nothing;
  - `ShoppingListScreen` shows the deletion and duplicate notices as snackbars driven by fields of `ShoppingUiState`;
  - the screen hides the input field, the checkboxes and the details for a read-only or gone list, and shows a conflict view for an item in conflict, so a refusal can only come from a sync that changes the state between the user's tap and the write.

## Goals / Non-Goals

**Goals:**

- The details reach the store and the server whole or not at all.
- Every refusal in the shopping list reaches the user exactly once, with its reason.
- No change in how the screen looks or acts when nothing is refused.

**Non-Goals:**

- Changing the edit rules of `TaskRepository` (what is refused and when).
- A notice for edits that the sync later finds refused by the server. These are already marked as not uploaded (spec "Read-only and gone lists").

## Decisions

### D1: Several edits in one `change` call

`TaskRepository.change(localId, vararg edits: TaskEdit)` applies the edits in order to the one parsed `VTodo`, inside the existing transaction, and stores the task once. The checks for conflict, read-only and gone run once, before any edit. A call without edits returns `Done` without writing. Existing calls with one edit compile unchanged.

Alternatives considered:

- A new `TaskEdit.Details(summary, categories, quantity)`. It duplicates the three existing edits and needs a way to say "leave unchanged" for each field.
- A transaction around three `change` calls in the ViewModel. It puts Room transactions into the app module, and the first call's write would still bump the change counter on its own.

`save` builds the list of edits as today (rename only with a new non-empty name, categories only when they differ, quantity only when it differs) and makes one call. Nothing is called when the list is empty.

### D2: Edits return their result; refusals become one notice field

The helper becomes `edit(sync) { … }: EditResult`. On `Done` it calls `sync.afterLocalChange()`. On a refusal it sets `Screen.refused = Refused(name, reason)`, and `ShoppingUiState.refused` carries it to the screen. `reason` is an enum of the four refusals (`CONFLICT`, `READ_ONLY`, `LIST_GONE`, `NOT_FOUND`), mapped from `EditResult` in one place.

- `toggle`, `save`, `endDuplicate` and the deletion pass their item's name.
- `add` passes the typed name, and `ItemAdder.add` returns the `EditResult` of `create` or of the reuse.
- `endDeletion` treats `NotFound` as done: the item is gone either way (spec "Refused edits are pointed out").

A newer refusal replaces an older one that is still shown. The user needs the latest reason, and two quick refusals almost always have the same reason.

Alternatives considered:

- A `SharedFlow` of one-off events. A state field matches the deletion and duplicate notices, survives recomposition, and is easy to test through `state`.
- Throwing on refusal. Refusals are expected outcomes, and the repository already models them as values.

### D3: The notice is a snackbar without an action

`RefusalSnackbar` shows the message for `state.refused` with `SnackbarDuration.Short` and then calls `actions.onEndRefusal()`, which clears the field. It has no action: there is nothing to undo, and an item in conflict is already marked in the list and opens its conflict view on a tap. The snackbar host queues it behind a deletion or duplicate notice that is still shown.

There is one string per reason, with the item name as `%1$s`, in `values/` and `values-de/`:

| Reason | English | German |
|---|---|---|
| CONFLICT | `%1$s not saved: it has a conflict to resolve.` | `%1$s nicht gespeichert: Es gibt einen Konflikt zu lösen.` |
| READ_ONLY | `%1$s not saved: this list can only be read now.` | `%1$s nicht gespeichert: Diese Liste kann jetzt nur noch gelesen werden.` |
| LIST_GONE | `%1$s not saved: this list is gone from your account.` | `%1$s nicht gespeichert: Diese Liste ist nicht mehr in deinem Konto.` |
| NOT_FOUND | `%1$s not saved: it no longer exists.` | `%1$s nicht gespeichert: Den Eintrag gibt es nicht mehr.` |

### D4: Offline behaviour and failure modes

None of the edits talks to the server. Refusals depend only on the local state that the last sync wrote, so offline nothing changes: edits are stored at once as before, and a refusal can only follow a sync that ran before the device went offline. If the app process dies after a refusal and before the notice shows, the notice is lost. Nothing was stored in that case, so the list still shows the true state.

## Risks / Trade-offs

- [A sync uploads in the middle of the details write] → It cannot. The write is one transaction, and the sync reads either the old or the new pending version. If it read the old one, the grown change counter makes it run again.
- [The typed text of a refused add is gone] → The notice names the item. Keeping the text would mean undoing the field's clear after the fact (see proposal, Out of scope).
- [A second refusal replaces the first notice] → Accepted in D2. Both edits are refused and the list shows the stored state, so nothing is lost silently.
- [Varargs make an empty call possible] → It returns `Done` without writing, and `save` does not call it with no edits.

## Test strategy

- **`data`, on the JVM with Robolectric and an in-memory Room database** (`TaskRepositoryTest`):
  - several edits in one call give one stored version with all fields and raise the change counter once;
  - a refused call with several edits stores none of them;
  - a call without edits writes nothing.
- **`app`, ViewModel tests with Robolectric** (new `ShoppingRefusalsTest`, on the `TestApp` dependencies). Each refusal reason is driven directly: the test changes the stored task or list after the screen state has read the item, then calls `toggle`, `save`, `add`, `endDuplicate` and `endDeletion`. It checks `state.refused`, the stored item, and that no sync was asked for. The screen hides these controls once the flow updates, so the race cannot be reproduced in a Compose test.
- **`app`, Compose tests:**
  - the details test expects the name, category and quantity in one stored change;
  - one test per language shows a refusal notice, by making the item a conflict while its details are open and saving;
  - a deletion whose item a sync already removed shows no notice.
- **Coverage:** the changed code sits in `data` and `app`, which are covered by the tests above. The thresholds of `code-quality` stay as they are.
