# Proposal

## Why

Kombu relies on Nextcloud's sharing for every household list, but sharing a list still means leaving the app for the Nextcloud web interface (issue #6, first point). Setting up a new shopping list, chore list or plan calendar for the household should work from where the list is created and chosen.

## What Changes

- The owner of a shopping list, chore list or plan calendar can share it from Kombu: from the screens to manage shopping lists, to choose the chore list and to choose the plan calendar.
- A share screen searches the Nextcloud users and groups by name, adds the chosen ones, and lists who already has access.
- Shares made in Kombu always allow editing. Shares made elsewhere are listed as they are, read-only ones marked as such.
- Kombu only adds shares. Changing or removing a share stays in Nextcloud; the share screen says so.
- After creating a new list or calendar, Kombu offers to share it right away; the user can skip it.
- Sharing needs network; without it Kombu says so and changes nothing.
- Out of scope: removing or changing shares, read-only shares from Kombu, public links, sharing lists the user does not own, sharing recipes.

## Capabilities

### New Capabilities
- `caldav-sharing`: the client side of Nextcloud's CalDAV sharing: reading the shares of a collection, searching users and groups, and adding a share.

### Modified Capabilities
- `sharing`: new requirements for sharing a list or calendar from Kombu, searching people, the list of shares and sharing a new list. The capability is introduced by the change `shared-list-names`, which this change builds on.

## Impact

- `caldav-client`: a `POST` with Nextcloud's `oc:share` body on a collection, a `PROPFIND` of `oc:invite` with the sharees, and a `principal-property-search` `REPORT` on the principals collection; the fake CalDAV server learns them.
- `data`: a repository for shares that also updates the stored shared state of the list (from `shared-list-names`) after a successful share.
- `app`: a share screen reached from the three choice screens, and a "Share now?" step after creating a list or calendar; strings in en + de.
- Depends on `shared-list-names` (ownership, `sharedByMe` and the share symbol). Implement and archive that change first.
- No new dependency. Relies on the fixed decision that sharing uses Nextcloud's own sharing, on R1 (shares made in Kombu look the same in Nextcloud Calendar and Tasks), R2 (nothing is removed or changed silently: Kombu only adds) and R5.
