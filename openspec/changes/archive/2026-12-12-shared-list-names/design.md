# Design

## Context

- `CalDavClient` discovers collections with one `PROPFIND` (depth 1) on the calendar home. Task lists ask for display name, color, components, ctag, sync token and privileges. Calendars ask for `DAV:owner` in addition and derive `owned` by comparing it with the principal.
- The app decides "shared by another account" for task lists with a URL heuristic (`_shared_by_` in the last path segment), duplicated in `ManageListsViewModel` and `ChoreListsScreen`. The plan calendar screen uses `owned`.
- The local lists (Room) and the plan calendar store the name; `TaskPullStep` and `MealPullStep` refresh it from the server on every sync.
- Nextcloud appends ` (<owner display name>)` to the display name of a shared calendar for the invited account. It also offers `{http://nextcloud.com/ns}owner-displayname` and, to the owner, `{http://owncloud.org/ns}invite` with the list of sharees. These facts come from knowledge of Nextcloud's CalDAV backend. The spike that was to confirm them on the household server (task 1.1) was skipped at the maintainer's request, so the fake server encodes this description and the device check (task 5.2) is the first contact with the real responses.

See proposal.md for the motivation.

## Goals / Non-Goals

**Goals:**
- One place that knows how Nextcloud names and shares collections: the CalDAV client.
- The same shared state for task lists and calendars, stored on the device and shown offline.

**Non-Goals:**
- Writing anything to the server (no renames, no per-sharee display name).
- Public links and federated shares: they do not count as "shared" for the symbol.

## Decisions

### D1 Read three more properties during discovery

Both discoveries ask for `DAV:owner`, `nc:owner-displayname` and `oc:invite`. The client parses `oc:invite` only as far as it needs: whether it lists at least one sharee (a user or group principal). Custom property parsers are registered with dav4jvm next to the existing ones; if registration turns out awkward, the client reads the raw XML of the response for these two properties.

- Alternative: a second request per collection for the share list. Rejected: one `PROPFIND` already returns everything, and Nextcloud answers `oc:invite` only for collections the account owns, so it costs nothing for shared ones.

### D2 Strip the suffix in the client, and only when it is exactly the owner

`TaskList` and `EventCalendar` get `owned: Boolean`, `ownerName: String?` (only when not owned) and `sharedByMe: Boolean` (only when owned). For a collection that is not owned and has a known owner display name `O`, the client removes a trailing ` (O)` from the display name, and nothing else. Everything that reads names (choice screens, sync, titles) gets the clean name without knowing about Nextcloud.

- Alternative: strip in the UI. Rejected: every screen would have to repeat it, and the stored name would still carry the suffix.
- Alternative: strip any trailing parenthesis on shared collections. Rejected: it would cut names like `Party (Samstag)` (spec sharing, "Names of shared lists").

### D3 Ownership from `DAV:owner` for task lists too

`owned` for task lists is computed as for calendars: `DAV:owner` resolved against the response URL equals the principal. A missing `DAV:owner` counts as owned, so that servers without it do not mark every list as shared. The URL heuristic `_shared_by_` is removed from the app. Calendars keep their rule from meal-plan: without `DAV:owner` a calendar is not owned, because Kombu writes the slot times into the description only of a calendar it owns (design D3 of meal-plan).

### D4 Store the shared state with the local list and the plan calendar

The local task list gets the columns `owned`, `owner_name` and `shared_by_me` (Room migration; old rows start as owned and not shared until the next sync fills them). The plan calendar choice stores the same three values next to its name. The pull steps refresh them on every sync together with the name, and the choice screens write them when the user chooses or creates a collection.

Offline and on a failed discovery, the stored values stay as they are; the symbol then shows the state of the last successful sync (spec sharing, "Share symbol", scenario "Offline").

### D5 One share-symbol composable

`ShareMark(owned, ownerName, sharedByMe)` draws a small "group" symbol (Material Symbols, Apache-2.0, as the other icons) after the name, or nothing when the collection is not shared. Its content description follows spec sharing, "The share symbol is announced". In titles it sits inside the clickable title row so that it does not take a touch target of its own.

New strings (en + de): `share_by_owner` ("Shared by %1$s" / "Geteilt von %1$s"), `share_by_you` ("Shared by you" / "Von dir geteilt"), `share_by_other` ("Shared by another account" / "Von einem anderen Konto geteilt"). The three old texts `lists_shared`, `chore_lists_shared` and `plan_calendars_shared` go away.

## Risks / Trade-offs

- [The suffix format differs between Nextcloud versions, or a sharee's own rename removes it] → D2 only strips an exact match, so the worst case is the old behavior. The spike (task 1.1) records the real format and response in a fixture.
- [`oc:invite` is not returned for some setups] → `sharedByMe` is then false, and own lists show no symbol; shared-with-me lists are unaffected.
- [Rows from before the migration have no shared state until the next sync] → the first sync after the update fills them; until then no symbol is shown, nothing is lost.
- [Other CalDAV servers] → without the Nextcloud properties names stay unchanged and ownership comes from `DAV:owner` (D3).

## Migration Plan

One Room migration (8 to 9) adds three columns with defaults to the task lists and two to the plan calendar, which is a Room table as well; lists whose address contains `_shared_by_` start as not owned. No server change. Rollback: an older app version ignores the new columns only after a destructive downgrade; downgrades are not supported, as before.

## Test Strategy

- `caldav-client` (JVM): the fake CalDAV server learns `DAV:owner` for task lists, `nc:owner-displayname`, `oc:invite` and the appended suffix for shared collections. Tests cover every scenario of the new caldav-tasks and caldav-events requirements, including `Party (Samstag)`, a missing owner name and a server without the Nextcloud properties. A fixture from the spike pins the real response.
- `data`: a migration test for the new columns; repository tests that choosing a list stores the shared state.
- `sync`: the pull steps refresh name and shared state, and keep them on a failed discovery.
- `app` (Robolectric): `ShareMark` for the three states and their descriptions in English and German; the choice screens, the shopping title and menu, and the plan and household titles show the symbol.
- Device: the spike and a final check with a list shared between two real accounts.

Coverage stays above the thresholds because each new branch has a JVM test.
