# Proposal

## Why

When another account shares a list or calendar, Nextcloud shows it to the invited account with the owner's name appended, for example `Einkauf (Sam)`. Kombu shows that name everywhere, in titles and menus, although the household thinks of it as just `Einkauf` (issue #6, second point). At the same time Kombu marks shared lists only with the text "Shared by another account" on the choice screens, and not at all for the user's own lists that others use.

## What Changes

- Kombu shows the name of a list or calendar shared by another account without the owner's name that Nextcloud appends for the invited account.
- A share symbol marks every list and calendar that is shared, in both directions: shared with the user by another account, and owned by the user and shared with other accounts or groups. It replaces the text "Shared by another account".
- The symbol appears wherever Kombu names a list or calendar: the screens to choose shopping lists, the chore list and the plan calendar, the title and the title menu of the shopping list, and the titles of the plan and household areas.
- Screen readers announce the symbol as "Shared by <owner>" or "Shared by you".
- The CalDAV client reports for task lists, as it already does for calendars, whether the account owns them, plus the owner's display name and whether an own collection is shared.
- Out of scope: sharing a list from Kombu (change `list-sharing`), renaming lists, public links.

## Capabilities

### New Capabilities
- `sharing`: how Kombu names and marks lists and calendars that are shared between accounts. The change `list-sharing` later adds sharing from Kombu to it.

### Modified Capabilities
- `caldav-tasks`: new requirements for the owner and sharing of task lists and for their names without the appended owner.
- `caldav-events`: new requirements for the owner and sharing of calendars and for their names without the appended owner.
- `shopping-list`: "Managing lists" marks shared lists with the share symbol instead of a text.
- `household-chores`: "Choosing the chore list" marks shared lists with the share symbol instead of a text.
- `meal-plan`: "Choosing the plan calendar" marks shared calendars with the share symbol instead of a text.

## Impact

- `caldav-client`: more properties in the collection discovery (`owner`, Nextcloud's owner display name and share list), new fields on `TaskList` and `EventCalendar`; tests against the fake CalDAV server, which learns these properties.
- `data`/`sync`: the local task lists and the plan calendar store the shared state and the owner's name (Room migration), refreshed on every sync, so that the symbol also shows offline.
- `app`: a share-symbol composable used in the screens listed above; the URL heuristic `_shared_by_` in the list screens goes away.
- No new dependency. Relies on R1 (nothing is written to the server; only reading changes), R4 (no real names in tests or fixtures) and R5 (texts as resources).
- Behavior with servers other than Nextcloud: without the Nextcloud properties, names are shown as the server sends them and ownership comes from `DAV:owner`.
