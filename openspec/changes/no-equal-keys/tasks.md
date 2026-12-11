# Tasks

## 1. Routes

- [ ] 1.1 Add `attempt: String = ""` to every route a tap opens (design D1). `ManageLists`, `PlanCalendars`, `SlotTimes`, `ChoreLists`, `Fairness`, `Account` and `SignInAgain` become data classes. `Categories`, `TaskConflict`, `Conflict`, `MealConflict` and `Share` get the field. The KDoc on each route names design D1. Update all callers (`Route.Account` → `Route.Account()`, and so on) in `KombuApp.kt`, `HouseholdEntries.kt`, `ShoppingEntries.kt`, `PlanEntries.kt` and the tests. Switch `report/ScreenKeys.kt` to `is` checks (design D4). Verify: the app and all tests compile, and the existing navigation, report and screen-key tests pass.
- [ ] 1.2 Add `Route.again()` in `ui/navigation`, with KDoc (design D1). Verify with JVM tests: every route a tap opens comes back equal except for a fresh, non-empty attempt, and a root throws.
- [ ] 1.3 Verify in `RouteSavingTest` that `Account`, saved by a stand-in `@SerialName` object as the earlier data object, restores as `Route.Account()` with the empty attempt.

## 2. The rule in the helpers

- [ ] 2.1 `openFrom` and `replaceFrom` add `route.again()` when an equal key is anywhere on the back stack (design D2). Update their KDoc. Verify with JVM tests in `BackStackTest`:
  - an equal key further down gives a fresh attempt and leaves the rest in order;
  - no equal key keeps the empty attempt;
  - `replaceFrom` follows the same rule;
  - a table-driven test: every route a tap opens, already further down, then tapped from a screen a link opened, leaves all keys distinct;
  - `remove` of the upper of two cooking modes leaves the lower one in place.
- [ ] 2.2 Robolectric tests for the spec scenarios:
  - "Cook from a recipe view a link opened" (in `LinkImportTest` or `CookingLinkTest`): back walks through all four screens, and the earlier cooking mode keeps its ticks;
  - "Settings from a household a tag opened" (in the chore-tag tests);
  - "Edit from a recipe view a link opened": back reaches the first editor with its unsaved name;
  - "Saving the upper of two editors": only the upper editor closes.

  Verify: these tests pass, and they fail when `openFrom` adds the route unchanged.

## 3. Integration

- [ ] 3.1 Run `./gradlew check` and verify every quality gate is green, with no new baseline or suppression.
- [ ] 3.2 Check on a device: open the settings from the shopping list, scan a room tag, tap "Settings" in the household area, then press back three times. Expected: household area, earlier settings, shopping list.

## Workflow follow-up

- Run a code review at level high before the next dev tag, then archive the change.
