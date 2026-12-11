# Design

## Context

navigation-guards routes every tap through `openFrom`, `closeFrom` and `showAreaFrom` in `ui/navigation/BackStack.kt`. Links from outside the app and the results of the link import still call `add` directly:

- `openCooking` in `KombuApp.kt` checks only whether cooking mode of the recipe is already on top. Otherwise it adds `RecipeDetail(localId)` and then `Cooking(localId, step)`, even when that recipe view is on top already.
- `AppLink.Import` adds `RecipeEditor(sharedText = text)`. The same text shared twice gives two equal keys.
- `LinkImportEntry.onResult` calls `backStack.remove(key)` and then adds `RecipeEditor(linkDraft = draft)` or `RecipeDetail(localId)`, whatever `remove` returned. Two cases follow. The result of an import that was left still opens a screen. And a draft or recipe view equal to one further down is added a second time. `openLinkImport` closes an earlier import of the same link, but not the editor that import may already have opened.

Navigation 3 decorates each entry by its key: saveable state (`rememberSaveableStateHolderNavEntryDecorator`) and the view-model store (`rememberViewModelStoreNavEntryDecorator`). Equal keys on one back stack therefore share these, and when one entry is popped the other may lose them. We did not confirm the library's exact behavior. The design avoids equal keys altogether, so it does not depend on it.

## Goals / Non-Goals

**Goals:**
- No navigation from outside the app ever puts two equal keys on the back stack.
- A link import that is gone does not navigate.
- An editor that holds the user's edits is never closed to make room (R2).

**Non-Goals:**
- Guarding links from outside by the screen on top. They open whatever is on top (spec navigation, "Links from outside are not held back").
- Deciding which of two cooking modes of one recipe a notification reuses. A notification opens cooking mode of its own unless cooking mode of the recipe is on top.
- Changing how the link import works or what it shows.

## Decisions

### D1 Screens from outside get an attempt of their own

`Route.RecipeDetail` and `Route.Cooking` get `attempt: String = ""`, as `Route.LinkImport` already has and `Route.RecipeEditor` gets (D3). `openRecipeFromOutside(localId)` in `BackStack.kt` does nothing when a view of that recipe is on top, with any servings. Otherwise it adds `RecipeDetail(localId, attempt = <new UUID>)`. Its key therefore equals no view further down, so the two share no saved state or view model. The recipe view from a link import and from a timer notification opens through it. A view opened by a tap keeps `attempt = ""`.

Nothing on the back stack moves or is removed. Screens below may belong to the same recipe, such as its cooking mode above its view, and moving one of them would leave the other out of order. Two views of one recipe may then be on the back stack, as after any two separate ways to the same recipe. Back shows each in turn.

*Alternatives:*
- Move an equal screen further down to the top. This was the first implementation. The review rejected it: a view moved to the top leaves its cooking mode or editor behind without a view below. Matching a view by its id whatever its servings made it hit more often.
- Skip the add when an equal key exists anywhere. Rejected: the screen the link asks for would stay hidden below whatever is on top.

### D2 Cooking from a timer notification

The back-stack part of `openCooking` moves into `BackStack.kt` as `openCookingFromOutside(localId, step)`, so that it can be tested on the JVM. The check that the recipe still exists stays in `KombuApp.kt`, because it needs the repository. The rules:

1. If cooking mode of the recipe is on top, nothing happens (as today).
2. Otherwise `openRecipeFromOutside(localId)` (D1). A view of that recipe on top, with any servings, stays and gets no second one.
3. Then `Cooking(localId, servings = <the servings of the view below>, step = step, attempt = <new UUID>)` opens on top.

Cooking mode takes the servings in the key of the view below, so that it shows the amounts of that view when a planned meal opened it. The notification carries no servings of its own. A cooking mode of the recipe further down stays where it is, with its ticks.

### D3 Editors from outside get an attempt of their own

`Route.RecipeEditor` gets `attempt: String = ""`, as `Route.LinkImport` already has. A shared text and every link-import draft set it to a fresh `UUID`. Each such editor is therefore its own key, and an earlier editor with the same draft stays below it with its edits. An editor of an existing recipe or a new empty one keeps `attempt = ""`. It is opened by a tap through `openFrom`, so it can never be pushed twice.

The field has a default, so a back stack saved by an earlier version still restores (the keys are `@Serializable`).

*Alternative:* close an earlier editor with the same draft. Rejected: it may hold edits (R2).

### D4 A link import acts only while it is on the back stack

`onResult` first calls `backStack.remove(key)`. Only if that returns `true` does it go on: it opens the editor with a fresh attempt (D3), opens the recipe view through `openRecipeFromOutside` (D1), or shows the message for the next sync. If the import is already gone, it does nothing.

`remove` rather than "on top" is deliberate. The import replaces itself without a tap, and a screen from outside may have opened above it in the meantime. The import is still the user's current task then, and its result should still arrive.

Nothing talks to the server in a new way. A Cookbook import whose screen was left has already reached the server. The sync it started brings the recipe, as for a link shared again (recipe-from-link). Offline there is no Cookbook step, and a page that loads while the device is offline fails as before.

## Risks / Trade-offs

- **[Two views or cooking modes of one recipe on the back stack]** → Only when a link from outside asks for a recipe that is open further down. Each is its own screen with its own state, and back shows each in turn; nothing on the back stack moves.
- **[Cooking mode from a notification at the wrong servings]** → It takes the servings in the key of the view below. Servings the user changed by hand, in the view or in the earlier cooking mode, are not in a key and are not carried over. Carrying them in the timer's notification is left for a later change.
- **[A tap from a screen opened from outside can still push an equal key]** → A recipe view or cooking mode from outside sits above whatever is on the back stack. A tap from it, such as Cook at the same servings, Edit, the conflict view or the plan calendars, builds a key without an attempt that may equal one further down. Those two screens then share state, and `remove(key)` closes the lower one. It needs a screen of the same recipe, or the same single screen, further down, and it was possible before this change in other ways. Accepted for now at the maintainer's decision (2026-12-11); a follow-up change gives taps a general rule, for example that `openFrom` never pushes a key that is already on the back stack.
- **[A notification opens a fresh cooking mode]** → A cooking mode of the recipe further down keeps its ticks but is not reused; the new one starts with nothing ticked. Which cooking mode to reuse stays a non-goal.
- **[Two editors of the same shared draft are confusing]** → They appear only when the user shares the same thing twice. Back shows the earlier one, with its edits, rather than losing it.
- **[An old saved back stack without `attempt`]** → It restores with `attempt = ""`. That key can still equal another empty-attempt key only if both were saved that way, which the old version could already produce. It is no worse than today.

Test strategy:
- JVM tests in `BackStackTest` for `openRecipeFromOutside`: not present, on top with other servings, further down with its cooking mode above it. Also for `openCookingFromOutside` with: an empty stack, the recipe view on top, the recipe view with other servings on top, cooking on top, a recipe view and cooking mode further down. Each checks that no two keys are equal.
- Robolectric:
  - `CookingLinkTest`: the timer notification above the recipe view. Back goes to the recipe view, then to the list.
  - The same text shared twice: back from the second editor shows the first with its edits.
  - `LinkImportTest`: back while `FakeLinkImports.pageAnswer` is pending, then complete the answer. No editor opens.
  - `LinkImportTest`: an import of the recipe being cooked opens its view above cooking mode. Back goes to cooking mode, then to the earlier view, then to the list.
- The existing link, share and cooking tests show the normal paths still work.
- The helpers are small and fully covered, so the coverage thresholds hold.
- Device: tap a running timer's notification from the recipe view.

## Migration Plan

Code-only. The new route field has a default, so saved back stacks keep restoring. Rollback is a revert.
