# Tasks

## 1. Back-stack helpers

- [x] 1.1 Add `openFrom`, `closeFrom` and `showAreaFrom` in `ui/navigation/BackStack.kt` and move `showArea` and `openLinkImport` there (design D1). Replace `openFromArea` at its call sites and turn `OpenFromAreaTest` into a JVM test of all three helpers: own key on top, other key on top, same key twice, only entry, plan with a day. Verify with `./gradlew :app:testDebugUnitTest`.

## 2. Wiring

- [x] 2.1 Recipe list and recipe view (`KombuApp.kt`): open recipe, create, link import from the list, sign in again, edit, resolve, cook, choose plan calendar through `openFrom`; open list and show plan through `showAreaFrom`; the recipe view's back and the recipe conflict's back through `closeFrom` (design D2). Verify with a Robolectric test that a double tap on a recipe opens one recipe view and back returns to the list.
- [x] 2.2 Plan, shopping and household entries: open conflict, open recipe, categories and sign in again through `openFrom`; the plan's open list through `showAreaFrom`. Verify with the existing plan, shopping and household UI tests that every one of these screens still opens.
- [x] 2.3 Replace the shared `back` lambda with `closeFrom(key)` for every sub-screen: plan calendars, meal conflict, slot times, manage lists, categories, task conflict, chore lists, fairness, settings. Verify with a Robolectric test that a double tap on the back arrow of "Manage lists" leaves the shopping list open, and with the existing tests that each back arrow still returns.

## 3. Integration

- [x] 3.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression.
- [x] 3.2 Check on a device: a tap on the area being left after an area switch opens nothing; a quick double tap on a recipe and on a back arrow moves one step; a timer notification still opens cooking mode. Skipped at the maintainer's request on 2026-12-11: no device check was run; the JVM and Robolectric tests of 3.1 cover these paths.

## Workflow follow-up

- Apply only after settings-menu is archived (it renames `openFromArea`).
- Archive the change after the project's review requirements are satisfied.
