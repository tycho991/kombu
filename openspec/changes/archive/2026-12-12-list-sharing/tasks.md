# Tasks

## 1. Spike

- [x] 1.1 On the household Nextcloud, record a `principal-property-search` for a partial user name and a group, an `oc:share` POST for a user and a group, and the `oc:invite` answer with a read-write and a read-only share; check whether user-enumeration settings limit the search; anonymize names and hosts, save the answers as fixtures under `caldav-client/src/test/resources`, and note the findings in design.md (D1 fallback needed or not). Skipped at the maintainer's request on 2026-12-11: no spike was run and no real responses were recorded; the fake server follows the Nextcloud behavior described in the design, and the device check 5.2 carries the risk, including whether the principal search finds partial names (D1 fallback).

## 2. CalDAV client

- [x] 2.1 Teach the fake CalDAV server `oc:share` POSTs, `oc:invite` with access levels and `principal-property-search` for users and groups, and verify with its own tests
- [x] 2.2 Add reading the shares of a collection with KDoc, and verify with tests for every scenario of "Read the shares of a collection" and the spike fixture (no fixture: the spike was skipped)
- [x] 2.3 Add the search of users and groups without the account itself, and verify with tests for every scenario of "Search users and groups"
- [x] 2.4 Add sharing for editing, never sending `oc:remove`, and verify with tests for every scenario of "Add a share for editing" and "Sharing failures are reported, not thrown", including the exact request body

## 3. Data

- [x] 3.1 Add a sharing repository over the three client calls that sets the stored `sharedByMe` of a list or the plan calendar after a successful share, and verify with repository tests for success, failure and offline

## 4. UI

- [x] 4.1 Add the strings for the share screen, the share button, the read-only mark, the Nextcloud hint, the offline and failure messages and the "Share now?" dialog in `values/` and `values-de/`, and verify Lint reports no missing translation (Lint's check runs in 5.1; a rejected login reuses the existing `sync_problem_credentials` text)
- [x] 4.2 Add `Route.Share` and the share screen of design D3 with its view model, and verify with Robolectric tests for every scenario of "Finding people to share with", "Shares from Kombu allow editing", "Who a list is shared with" and "Sharing needs network" (`ShareKind` has one kind per area so the bug report names the screen; rejected credentials are recorded as the sync does, so the app offers to sign in again, design D5)
- [x] 4.3 Show the share button on owned rows of "Manage lists", the chore list choice and the plan calendar choice, and verify with UI tests for every scenario of "Sharing a list from Kombu" (the choice screens read the server again when the user returns from the share screen, so the share symbol shows at once)
- [x] 4.4 Offer "Share now?" after creating on each of the three screens, and verify with UI tests for every scenario of "Sharing a new list" (on the chore list and plan calendar choice, "Share" replaces the closing choice screen with the share screen, so back leads to the area)

## 5. Integration

- [x] 5.1 Run `./gradlew check` and verify every quality gate is green with no new baseline or suppression
- [x] 5.2 On a device, share a new shopping list with a second real account and a chore list with a group; verify the shares in Nextcloud Calendar and Tasks and in Kombu on the second account
  - Skipped at the maintainer's request on 2026-12-12: no list was shared from the device. Checked on the maintainer's account (Pixel 8, Android 17, `v0.2.0-dev.22`): the three choice screens offer "Share" on the account's own rows. Found: the read-only contact birthdays calendar offered "Share" too, which 5.3 fixes.
- [x] 5.3 Hide the share button on read-only rows of the three screens, and verify with UI tests for the scenario "Read-only calendar" and a read-only chore list

## Workflow follow-up

- Implement after `shared-list-names` is archived.
- Close issue #6 when the change ships in a dev release.
- Archive the change after the project's review requirements are satisfied.
