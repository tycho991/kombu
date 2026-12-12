# Design

## Context

- After `shared-list-names`, the CalDAV client reports `owned`, `ownerName` and `sharedByMe` for task lists and calendars and reads `oc:invite` during discovery, and the device stores the shared state of each list and of the plan calendar.
- Lists and calendars are chosen and created on three screens: "Manage lists" (shopping), the chore list choice and the plan calendar choice. Each already creates a collection by name with `MKCALENDAR`.
- Nextcloud shares calendars and task lists through the ownCloud/Nextcloud CalDAV sharing extension, which the Nextcloud Calendar web app also uses: a `POST` with an `oc:share` body on the collection, the current shares in the property `oc:invite`, and principals found with a `principal-property-search` `REPORT`. The spike on the household server (task 1.1) was skipped at the maintainer's request; the requests and answers follow the Nextcloud sharing extension as described here and are first checked against a real server in the device check (task 5.2).

See proposal.md for the motivation.

## Goals / Non-Goals

**Goals:**
- Share with a user or group in a few taps, where lists are chosen and created.
- Shares made in Kombu are indistinguishable from shares made in Nextcloud (R1).

**Non-Goals:**
- Removing or changing shares, read-only shares, public links, federated shares (see proposal).
- A household member list inside Kombu: Nextcloud groups serve that purpose.

## Decisions

### D1 Speak Nextcloud's CalDAV sharing, not the OCS sharee API

All three operations go through DAV in `caldav-client`, with the same HTTP engine and credentials as the rest of CalDAV:

```
 read shares   PROPFIND collection          <oc:invite>  -> sharees with href, name, access
 search        REPORT  principals/          <d:principal-property-search>
                                             match d:displayname (users and groups)
 share         POST    collection           <oc:share><oc:set>
                Content-Type: application/xml   <d:href>principal:principals/users/alex</d:href>
                                                 <oc:read-write/>
                                               </oc:set></oc:share>
```

- Alternative: the OCS sharee search of `files_sharing`. Rejected for now: a second API surface with its own error model, made for file shares. If the spike shows that `principal-property-search` finds nothing on servers that restrict user enumeration, the OCS search is the fallback, behind the same client function; the spec does not change.
- The `oc:share` body only ever contains one `oc:set`. Kombu never sends `oc:remove` (R2 and the proposal's scope).

### D2 Results like the other client operations

`readShares`, `searchPrincipals` and `share` return `NextcloudResult` like every other client call (spec caldav-sharing, "Sharing failures are reported, not thrown"). `share` checks ownership first from the collection's `owned` flag and returns a `NotOwner` outcome without sending anything, as `setDescription` does for calendars. The account itself is filtered out of the search by comparing principal addresses.

### D3 One share screen for all three kinds

A route `Route.Share(href, kind)` opens one screen for task lists and calendars alike. Top to bottom:

```
 +--------------------------------------+
 | <-  Share "Einkauf"                  |
 |--------------------------------------|
 | [ Search users and groups ...     ]  |
 |   Alex                         [+]   |
 |   Familie (group)              [+]   |
 |--------------------------------------|
 | Shared with                          |
 |   Kim                  read only     |
 | Shares are changed in Nextcloud.     |
 +--------------------------------------+
```

The search starts after the user typed two characters and paused for 300 ms; earlier results are dropped when a newer query answers. Tapping a match shares at once (one tap, no confirm), shows progress on that row, then moves the entry into "Shared with". After success the screen re-reads `oc:invite` and the data layer sets the stored `sharedByMe` of the list to true, so the share symbol shows without waiting for a sync.

### D4 Entry points

- The three choice screens show a trailing "share" icon button (Material Symbols `person_add`) on every row the account owns and may change, with the description "Share <name>". Rows of other accounts and read-only rows, such as the contact birthdays calendar Nextcloud makes for every account, show no button (spec sharing, "Sharing a list from Kombu").
- After a successful create on any of the three screens, a dialog asks "Share <name> now?" with "Share" and "Not now". "Share" opens the share screen; "Not now" closes the dialog and leaves the new list as created.

### D5 Offline and failures

The share screen checks the connection on open and on each action. Offline, it shows the notice and no search field (spec sharing, "Sharing needs network"). A failed search shows an inline message and keeps the field. A failed share shows a snackbar, leaves the row in the results and changes no stored state. Rejected credentials lead to the existing sign-in-again flow, as elsewhere.

### D6 Privacy

Search text and principals go only to the signed-in server. Kombu stores no search results and no sharees on the device; only the `sharedByMe` flag from `shared-list-names` is kept.

## Risks / Trade-offs

- [The server restricts user enumeration, so the principal search returns nothing for partial names] → the spike checks it; D1 names the OCS fallback. At worst the user types the full name or login name.
- [A share made from Kombu is wrong and cannot be undone in Kombu] → the share screen says that shares are removed in Nextcloud; accepted by the user's choice to keep removal out of Kombu.
- [Sharing a group adds people the user did not expect] → groups are marked as groups in the results.
- [Nextcloud changes the sharing extension] → it has been stable for years and is used by Nextcloud's own apps; client tests pin the request bodies.

## Migration Plan

No data migration; the change adds a screen and client calls. Rollback: revert the commits; shares made in the meantime stay in Nextcloud and are shown by `shared-list-names` as before.

## Test Strategy

- `caldav-client` (JVM): the fake CalDAV server learns `oc:share` POSTs, `oc:invite` with access levels and `principal-property-search` for users and groups. Tests cover every scenario of `caldav-sharing`, the exact request bodies, the `NotOwner` path that sends nothing, and offline and `401` results. Fixtures from the spike pin the real answers.
- `data` (JVM): the sharing repository updates `sharedByMe` after a successful share and leaves it on failure.
- `app` (Robolectric): the share screen in its states (offline, searching, results without existing sharees, a share in progress, success, failure, read-only marks, the Nextcloud hint); the share button only on owned rows of the three choice screens; the "Share now?" dialog after creating on each of them.
- Device: share a list with a second real account and a group, check it in Nextcloud Calendar and Tasks (R1) and in Kombu on the second account.

Every new branch has a JVM test, so coverage stays above the thresholds.
