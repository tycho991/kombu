# Tasks

## 1. Shared area menu and strings

- [x] 1.1 Add the strings `settings_title`, `settings_account` and one shared "More options" description in `values/` and `values-de/`, and verify Android Lint reports no missing translation
- [x] 1.2 Add the shared overflow-menu composable of design D1 (area entries, divider, "Settings" last) and verify it with a Compose test for order, divider and the settings callback

## 2. Menus in the four areas

- [x] 2.1 Recipe list: replace the account icon and the sort icon with the area menu holding both sort orders and "Settings"; verify with a UI test that no account icon is shown, the chosen order is marked and choosing the other order re-sorts the list
- [x] 2.2 Plan: rebuild its menu on the shared composable and add "Settings"; verify with a UI test that the menu ends with "Settings" with and without a chosen calendar
- [x] 2.3 Shopping: add the area menu with "Manage lists" and "Settings" and remove "Manage lists" from the title menu; verify with UI tests that the title menu offers only the chosen lists and the empty state still offers "Manage lists"
- [x] 2.4 Household: rebuild its menu on the shared composable and add "Settings"; verify with a UI test that the menu ends with "Settings" with and without a chosen chore list
- [x] 2.5 Wire `onOpenSettings` for all four areas in `KombuApp.kt` and verify with a navigation test that "Settings" opens the settings screen from each area and back returns to it; move existing tests that used the recipe-list account icon to the menu

## 3. Settings screen

- [x] 3.1 Title the screen "Settings", add the section heading "Account" above server, login name and logout, and remove unused strings such as `account_title`; verify with a UI test for title and section order and with Lint for unused resources
- [x] 3.2 Align the wording "account screen" with "settings screen" in the delta spec of the in-flight change `app-updates`, and verify `openspec validate app-updates` still passes

## 4. Integration

- [x] 4.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression
- [ ] 4.2 Check on a device that each area's menu sits at the right of the top bar, "Settings" is last, and German shows `Einstellungen`

  The maintainer chose to archive on 2026-12-10 with the build v0.2.0-dev.19 published; no result of the device check was reported. The order of the menu entries and the German text are covered by UI tests.

## Workflow follow-up

- Close issue #5 when the change ships in a dev release.
- Archive the change after the project's review requirements are satisfied.
