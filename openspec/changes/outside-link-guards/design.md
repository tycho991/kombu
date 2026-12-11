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
- Deciding which of two cooking modes of one recipe a notification reuses.
- Changing how the link import works or what it shows.

## Decisions

### D1 One helper for screens opened from outside

`NavBackStack<NavKey>.openFromOutside(route: NavKey)` in `BackStack.kt` removes every entry equal to `route` and then adds `route` on top. A screen opened this way is never there twice. One that was further down moves to the top.

The recipe view needs one more rule, because its key carries the servings a planned meal opened it with: `RecipeDetail(3, servings = 4)` is not equal to `RecipeDetail(3)`. `openRecipeFromOutside(localId)` therefore matches the views of the recipe by `localId`. The one nearest the top stays or moves to the top with its own key, so it keeps its servings, and any other view of the recipe is removed. Without one, `RecipeDetail(localId)` opens. The recipe view from a link import and from a timer notification opens through it.

Only keys without user edits go through these helpers: the recipe view and cooking mode. The view of a recipe moved to the top may lose its scroll position or scaled servings. That is acceptable for a screen the link asked to show again. Editors never go through it, see D3.

*Alternative:* skip the add when an equal key exists anywhere. Rejected: the screen the link asks for would stay hidden below whatever is on top.

### D2 Cooking from a timer notification

The back-stack part of `openCooking` moves into `BackStack.kt` as `openCookingFromOutside(localId, step)`, so that it can be tested on the JVM. The check that the recipe still exists stays in `KombuApp.kt`, because it needs the repository. The rules:

1. If cooking mode of the recipe is on top, nothing happens (as today).
2. Otherwise `openRecipeFromOutside(localId)` (D1). A view of that recipe on top, with any servings, stays and gets no second one.
3. Then `openFromOutside(Cooking(localId, step = step))`.

Rule 3 removes an equal cooking mode further down. That can only be one a notification for the same step opened earlier. Its ticks go with it, as they do when cooking mode is left.

### D3 Editors from outside get an attempt of their own

`Route.RecipeEditor` gets `attempt: String = ""`, as `Route.LinkImport` already has. A shared text and every link-import draft set it to a fresh `UUID`. Each such editor is therefore its own key, and an earlier editor with the same draft stays below it with its edits. An editor of an existing recipe or a new empty one keeps `attempt = ""`. It is opened by a tap through `openFrom`, so it can never be pushed twice.

The field has a default, so a back stack saved by an earlier version still restores (the keys are `@Serializable`).

*Alternative:* close an earlier editor with the same draft. Rejected: it may hold edits (R2).

### D4 A link import acts only while it is on the back stack

`onResult` first calls `backStack.remove(key)`. Only if that returns `true` does it go on: it opens the editor with a fresh attempt (D3), opens the recipe view through `openRecipeFromOutside` (D1), or shows the message for the next sync. If the import is already gone, it does nothing.

`remove` rather than "on top" is deliberate. The import replaces itself without a tap, and a screen from outside may have opened above it in the meantime. The import is still the user's current task then, and its result should still arrive.

Nothing talks to the server in a new way. A Cookbook import whose screen was left has already reached the server. The sync it started brings the recipe, as for a link shared again (recipe-from-link). Offline there is no Cookbook step, and a page that loads while the device is offline fails as before.

## Risks / Trade-offs

- **[A recipe view moved to the top loses its state]** → Only its scroll position and scaled servings, which a link from outside resets anyway. Its data comes from the database.
- **[Two editors of the same shared draft are confusing]** → They appear only when the user shares the same thing twice. Back shows the earlier one, with its edits, rather than losing it.
- **[An old saved back stack without `attempt`]** → It restores with `attempt = ""`. That key can still equal another empty-attempt editor only if both were saved that way, which the old version could already produce. It is no worse than today.

Test strategy:
- JVM tests in `BackStackTest` for `openFromOutside`: not present, on top, further down. Also for `openCookingFromOutside` with: an empty stack, the recipe view on top, the recipe view with other servings on top, cooking on top, the recipe view further down, an equal cooking mode further down.
- Robolectric:
  - `CookingLinkTest`: the timer notification above the recipe view. Back goes to the recipe view, then to the list.
  - The same text shared twice: back from the second editor shows the first with its edits.
  - `LinkImportTest`: back while `FakeLinkImports.pageAnswer` is pending, then complete the answer. No editor opens.
- The existing link, share and cooking tests show the normal paths still work.
- The helpers are small and fully covered, so the coverage thresholds hold.
- Device: tap a running timer's notification from the recipe view.

## Migration Plan

Code-only. The new route field has a default, so saved back stacks keep restoring. Rollback is a revert.
