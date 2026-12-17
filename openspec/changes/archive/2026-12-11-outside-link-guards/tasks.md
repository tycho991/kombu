# Tasks

## 1. Back-stack helpers

- [x] 1.1 Add `openFromOutside` and `openCookingFromOutside` in `ui/navigation/BackStack.kt` (design D1, D2), with KDoc. Verify with JVM tests in `BackStackTest`. For `openFromOutside`: not present, on top, further down. For `openCookingFromOutside`: empty stack, recipe view on top, recipe view with other servings on top, cooking on top, recipe view further down, equal cooking mode further down. After the review (two rounds): `openFromOutside`, which moved an equal screen to the top, is replaced by `openRecipeFromOutside`. A view or cooking mode from outside gets an attempt of its own, nothing below moves, and cooking mode takes the servings in the key of the view below (design D1, D2). The JVM tests cover the cases listed in the design's test strategy.
- [x] 1.2 Add `attempt: String = ""` to `Route.RecipeEditor` (design D3), and after the review to `Route.RecipeDetail` and `Route.Cooking` (design D1, D2). Verify with JVM tests that keys saved without `attempt` still decode.

## 2. Wiring

- [x] 2.1 `openCooking` in `KombuApp.kt` uses `openCookingFromOutside`; the existence check stays. Verify with a Robolectric test in `CookingLinkTest`: a notification tapped while the recipe view is on top opens cooking mode, and back returns to the recipe view and then to the list. The existing `CookingLinkTest` cases must still pass.
- [x] 2.2 A shared text opens `RecipeEditor(sharedText = …, attempt = <new UUID>)`. Verify with a Robolectric test: share a card, edit the name, share it again. Back from the second editor shows the first with the edited name.
- [x] 2.3 `LinkImportEntry.onResult` goes on only if `backStack.remove(key)` returns `true`. The editor gets a fresh attempt, and the recipe view opens through `openRecipeFromOutside` (design D1, D4). Verify with Robolectric tests in `LinkImportTest`:
  - back while `pageAnswer` is pending, then complete it: no editor opens and the list stays on top;
  - an import whose recipe view is already open below: the view is on top once;
  - after the review: an import of the recipe being cooked opens its view above cooking mode, and back goes to cooking mode, then to the earlier view.

## 3. Integration

- [x] 3.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression.
- [x] 3.2 Check on a device: leave cooking mode while a timer runs, tap its notification from the recipe view, and check that back goes to the recipe view and then to the list. Skipped at the maintainer's request on 2026-12-11: no device check was run; `CookingLinkTest` covers this path.

## Workflow follow-up

- Apply only after navigation-guards is archived (this change adds to its `navigation` spec and uses its `BackStack.kt`).
- Archive the change after the project's review requirements are satisfied.
