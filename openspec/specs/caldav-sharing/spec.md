# caldav-sharing Specification

## Purpose

The client side of Nextcloud's CalDAV sharing that Kombu uses: reading who a collection is shared with, finding users and groups to share with, and adding a share.

## Requirements

### Requirement: Read the shares of a collection
For a task list or calendar the account owns, Kombu SHALL read the accounts and groups it is shared with, each with its display name, whether it is a user or a group, and whether it may write.

#### Scenario: Two shares
- **WHEN** the account's list `Einkauf` is shared with the user `alex` for editing and with the group `familie` read-only
- **THEN** Kombu reports `alex` as a user that may write and `familie` as a group that may only read

#### Scenario: Not shared
- **WHEN** the account's list `Drogerie` is shared with nobody
- **THEN** Kombu reports no shares and no error

### Requirement: Search users and groups
Kombu SHALL search the server's users and groups whose display name or login name contains a given text, and report each with its display name, whether it is a user or a group, and the address needed to share with it. The account itself SHALL NOT be reported.

#### Scenario: Matching users and a group
- **WHEN** the server has the users `alex` (`Alex`) and `alexandra` (`Alexandra`) and the group `alex-fans`, and Kombu searches for `alex`
- **THEN** Kombu reports the two users and the group

#### Scenario: The account itself
- **WHEN** the signed-in account `sam` searches for `sam`
- **THEN** Kombu does not report `sam`

#### Scenario: No match
- **WHEN** Kombu searches for a text no user or group contains
- **THEN** Kombu reports an empty result and no error

### Requirement: Add a share for editing
Kombu SHALL share a task list or calendar the account owns with a user or group so that they may read and write it. Kombu SHALL NOT send any change to the existing shares of the collection.

#### Scenario: Sharing a list
- **WHEN** Kombu shares the account's list `Einkauf` with the user `alex`
- **THEN** `alex` finds `Einkauf` among their task lists and may write to it, and reading the shares of `Einkauf` reports `alex` as a user that may write

#### Scenario: Existing shares stay
- **WHEN** `Einkauf` is shared read-only with the group `familie` and Kombu shares it with `alex`
- **THEN** `familie` may still only read

### Requirement: Sharing failures are reported, not thrown
Every sharing operation SHALL report its outcome as a result: done, the account does not own the collection, offline, the credentials were rejected, or another failure. A failed share SHALL leave the collection's shares as they were.

#### Scenario: Not the owner
- **WHEN** Kombu is asked to share a list that another account owns
- **THEN** Kombu sends nothing and reports that only the owner may share it

#### Scenario: No network
- **WHEN** Kombu shares a list and the server cannot be reached
- **THEN** Kombu reports offline
