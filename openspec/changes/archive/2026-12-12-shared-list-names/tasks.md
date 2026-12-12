# Tasks

## 1. Spike

- [x] 1.1 On the household Nextcloud, share a task list and a calendar between two accounts and record the `PROPFIND` responses of owner and invited account (display name with suffix, `DAV:owner`, `nc:owner-displayname`, `oc:invite`), also after the invited account renames the list; anonymize names and hosts, save them as fixtures under `caldav-client/src/test/resources`, and note the findings in design.md. Skipped at the maintainer's request on 2026-12-11: no spike was run and no real responses were recorded; the fake server follows the Nextcloud behavior described in the design, and the device check 5.2 carries the risk.

## 2. CalDAV client

- [x] 2.1 Teach the fake CalDAV server owners, owner display names, share lists and the suffix for shared collections, and verify with its own tests
- [x] 2.2 Request and parse `DAV:owner`, `nc:owner-displayname` and `oc:invite` for task lists and calendars (design D1), add `owned`, `ownerName` and `sharedByMe` with KDoc, and verify with tests for every scenario of "Owner and sharing of task lists" and "Owner and sharing of calendars" (the spike fixtures fell away with 1.1)
- [x] 2.3 Strip the owner suffix only on an exact match (design D2) and verify with tests for every scenario of "Names of shared task lists" and "Names of shared calendars" and an own list with parentheses

## 3. Local storage and sync

- [x] 3.1 Add the columns `owned`, `owner_name` and `shared_by_me` to the local task lists with a Room migration, and verify with a migration test. The columns follow the existing camelCase naming: `owned`, `ownerName`, `sharedByMe`; migration 8→9 marks lists with `_shared_by_` in their address as not owned.
- [x] 3.2 Store the same values with the plan calendar choice and verify with a repository test. The plan calendar is a Room table too, so the same migration adds `ownerName` and `sharedByMe` to it.
- [x] 3.3 Refresh name and shared state in the task and meal pull steps, keep them on a failed discovery, and verify with sync tests
- [x] 3.4 Write the shared state when a list or calendar is chosen or created, and verify with repository tests. This covers the shopping lists, the chore list and the plan calendar.

## 4. UI

- [x] 4.1 Add the strings of design D5 in `values/` and `values-de/`, remove `lists_shared`, `chore_lists_shared` and `plan_calendars_shared`, and verify Lint reports no missing or unused strings
- [x] 4.2 Add the `ShareMark` composable and verify with Robolectric tests for the three states and their descriptions in English and German
- [x] 4.3 Show `ShareMark` on the screens to manage shopping lists, choose the chore list and choose the plan calendar, remove the `_shared_by_` heuristic, and verify with UI tests
- [x] 4.4 Show `ShareMark` in the shopping list title and title menu and in the titles of the plan and household areas, and verify with UI tests. The plan title shows the week instead of the calendar name, so the symbol follows the week there; a room opened in the household area shows the room name without a symbol.

## 5. Integration

- [x] 5.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression
- [x] 5.2 On a device with a list shared between two real accounts, check that the invited account sees the name without the owner, both accounts see the share symbol, and TalkBack announces it
  - Skipped in part at the maintainer's request on 2026-12-12: the invited account's view was not checked, as the maintainer's account has no list another account shares. Checked on the maintainer's account (Pixel 8, Android 17, `v0.2.0-dev.22`): the shopping list title, the list switcher, the household title and the chore list choice show the share symbol on the lists the account shares, and its accessibility description reads "Von dir geteilt" ("Shared by you"), which TalkBack announces; TalkBack itself was not switched on.

## Workflow follow-up

- Mention in issue #6 that the name part is done when the change ships in a dev release; keep the issue open for `list-sharing`.
- Archive the change after the project's review requirements are satisfied, before `list-sharing` is archived.
