# Tasks

## 1. Spike

- [ ] 1.1 On the household Nextcloud, share a task list and a calendar between two accounts and record the `PROPFIND` responses of owner and invited account (display name with suffix, `DAV:owner`, `nc:owner-displayname`, `oc:invite`), also after the invited account renames the list; anonymize names and hosts, save them as fixtures under `caldav-client/src/test/resources`, and note the findings in design.md

## 2. CalDAV client

- [ ] 2.1 Teach the fake CalDAV server owners, owner display names, share lists and the suffix for shared collections, and verify with its own tests
- [ ] 2.2 Request and parse `DAV:owner`, `nc:owner-displayname` and `oc:invite` for task lists and calendars (design D1), add `owned`, `ownerName` and `sharedByMe` with KDoc, and verify with tests for every scenario of "Owner and sharing of task lists" and "Owner and sharing of calendars" plus the spike fixtures
- [ ] 2.3 Strip the owner suffix only on an exact match (design D2) and verify with tests for every scenario of "Names of shared task lists" and "Names of shared calendars" and an own list with parentheses

## 3. Local storage and sync

- [ ] 3.1 Add the columns `owned`, `owner_name` and `shared_by_me` to the local task lists with a Room migration, and verify with a migration test
- [ ] 3.2 Store the same values with the plan calendar choice and verify with a repository test
- [ ] 3.3 Refresh name and shared state in the task and meal pull steps, keep them on a failed discovery, and verify with sync tests
- [ ] 3.4 Write the shared state when a list or calendar is chosen or created, and verify with repository tests

## 4. UI

- [ ] 4.1 Add the strings of design D5 in `values/` and `values-de/`, remove `lists_shared`, `chore_lists_shared` and `plan_calendars_shared`, and verify Lint reports no missing or unused strings
- [ ] 4.2 Add the `ShareMark` composable and verify with Robolectric tests for the three states and their descriptions in English and German
- [ ] 4.3 Show `ShareMark` on the screens to manage shopping lists, choose the chore list and choose the plan calendar, remove the `_shared_by_` heuristic, and verify with UI tests
- [ ] 4.4 Show `ShareMark` in the shopping list title and title menu and in the titles of the plan and household areas, and verify with UI tests

## 5. Integration

- [ ] 5.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression
- [ ] 5.2 On a device with a list shared between two real accounts, check that the invited account sees the name without the owner, both accounts see the share symbol, and TalkBack announces it

## Workflow follow-up

- Mention in issue #6 that the name part is done when the change ships in a dev release; keep the issue open for `list-sharing`.
- Archive the change after the project's review requirements are satisfied, before `list-sharing` is archived.
