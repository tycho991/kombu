# task-sync Specification

## Purpose

Keeps the task lists the user chose on the device and syncs them both ways with the user's Nextcloud: tasks can be read and changed without network, changes from other household members arrive on every sync, and concurrent changes to the same task are merged where both survive and left to the user where they collide. The shopping list and later the household chores build on it.

## Requirements

### Requirement: Choosing task lists
Kombu SHALL list the task lists of the signed-in account from the server, with name, color and whether the account may write to them. The user SHALL be able to choose which of them Kombu uses, to create a new task list, which Kombu then uses, and to stop using a list. Each chosen list SHALL have one use, shopping or chores, and at most one list SHALL be used for chores. Kombu SHALL download and sync only the chosen lists. The choice and the use SHALL be stored on the device.

#### Scenario: Choosing a shared list
- **WHEN** the account has the lists `Einkauf` and `To-do`, and the user chooses `Einkauf`
- **THEN** the next sync downloads the tasks of `Einkauf` and nothing of `To-do`

#### Scenario: Creating a list
- **WHEN** the user creates the list `Drogerie` while online
- **THEN** the list exists in Nextcloud, accepts tasks, and Kombu uses it

#### Scenario: Creating a list offline
- **WHEN** the user creates a list without network
- **THEN** Kombu creates nothing and reports that the server cannot be reached

#### Scenario: Lists chosen before
- **WHEN** Kombu is updated on a device that already uses the lists `Einkauf` and `Drogerie`
- **THEN** both lists keep their tasks and pending changes and are used for shopping

#### Scenario: One use per list
- **WHEN** the user chooses `Haushalt` for chores
- **THEN** `Haushalt` is synced like every chosen list and is not used for shopping

### Requirement: Stopping to use a list keeps pending changes unless confirmed
When the user stops using a list, Kombu SHALL remove its local tasks. If the list still has pending changes or conflicts, Kombu SHALL report their number and remove the list only after the user confirms. The list and its tasks on the server SHALL stay unchanged.

#### Scenario: List with pending changes
- **WHEN** the user stops using a list with two changes not yet uploaded
- **THEN** Kombu reports two pending changes and keeps the list until the user confirms

### Requirement: Complete local copy of chosen lists
After a successful sync, Kombu SHALL hold every task of every chosen list on the device, open and completed ones, with all their content. Reading tasks SHALL NOT need the network.

#### Scenario: Reading offline
- **WHEN** the device has no network after a successful sync
- **THEN** every task of the chosen lists is available, including completed ones

### Requirement: Offline editing of tasks
Kombu SHALL let the user create a task with a summary and categories, change its summary and categories, complete it, reopen it and delete it, all without network; for a chore also its due date, interval and effort. Each change SHALL be stored on the device at once and marked as pending until it is uploaded. A task SHALL have at most one pending change, which reflects its latest local state. A task created and deleted before it was uploaded SHALL leave nothing to upload.

#### Scenario: Ticking off in the supermarket
- **WHEN** the device has no network and the user completes `Milch`
- **THEN** `Milch` shows as completed at once and is uploaded on the next sync with network

#### Scenario: Created and deleted offline
- **WHEN** the user creates `Brot` offline and deletes it again before a sync
- **THEN** the next sync sends nothing for `Brot`

#### Scenario: Chore ticked off offline
- **WHEN** the device has no network and the user ticks off a chore
- **THEN** the new completion and the chore's new due date are stored at once and uploaded together on the next sync with network

### Requirement: Unused task content is kept
When Kombu uploads a task, it SHALL send the last synced version with only the properties the user changed in Kombu replaced. Every other property, parameter and component, such as reminders, priorities, due dates and the fields of other apps, SHALL survive unchanged. A task Kombu creates SHALL be readable by Nextcloud Tasks and other CalDAV clients.

#### Scenario: Reminder survives ticking off
- **WHEN** a task created in another app has a reminder, and the user completes it in Kombu
- **THEN** the uploaded task is completed and still has the reminder

### Requirement: Server changes are downloaded
On each sync, Kombu SHALL check every chosen list for changes. A list whose change tag is unchanged since the last sync SHALL NOT be downloaded again. For a changed list, Kombu SHALL download the tasks that are new or whose version changed, and SHALL update the list's name, color and whether it may be written.

#### Scenario: Another household member adds an item
- **WHEN** another member adds `Eier` to the shared list `Einkauf` in Nextcloud Tasks
- **THEN** after the next sync `Eier` is in Kombu's copy of `Einkauf`

#### Scenario: Unchanged list
- **WHEN** nothing changed in a chosen list since the last sync
- **THEN** the sync downloads no task of that list

### Requirement: Server deletions
When a task Kombu has synced is no longer on the server, Kombu SHALL remove it locally if it has no pending change. If it has a pending change, Kombu SHALL keep the local version and mark a conflict.

#### Scenario: Deleted elsewhere, unchanged here
- **WHEN** another member deletes `Eier` on the server and Kombu has no change to it
- **THEN** after the next sync `Eier` is gone in Kombu

#### Scenario: Deleted elsewhere, changed here
- **WHEN** another member deletes `Eier` on the server while the user renamed it to `Bio-Eier` offline
- **THEN** the next sync keeps `Bio-Eier` locally as a conflict and uploads nothing for it

### Requirement: Pending changes are uploaded without overwriting
On each sync Kombu SHALL upload every pending change of the chosen lists: create new tasks, change changed ones and delete deleted ones. It SHALL write a task only if the server still holds the version Kombu last synced, and create one only if no task exists at its address. After a successful upload, the server's resulting version SHALL become the new synced version.

#### Scenario: Upload after going online
- **WHEN** the user completed two tasks and created one offline, and the network returns
- **THEN** the next sync uploads all three changes and none of them is pending afterwards

### Requirement: Concurrent changes are merged per property
When the server holds a newer version of a task with a pending change, Kombu SHALL compare both versions with the last synced version, property by property. A property changed on one side only SHALL take that side's value, and a property changed identically on both sides SHALL take that value. Kombu SHALL upload the merged task, guarded by the server version it merged with.

#### Scenario: Ticked off here, renamed there
- **WHEN** the user completes `Milch` offline while another member renames it to `Hafermilch` on the server
- **THEN** the next sync uploads the task as `Hafermilch`, completed, and reports no conflict

#### Scenario: Ticked off on both sides
- **WHEN** the user and another member both complete `Milch` before a sync
- **THEN** the next sync reports no conflict and the task stays completed

### Requirement: Colliding changes become conflicts
When the same property of a task was changed differently on the device and on the server, Kombu SHALL NOT upload the task and SHALL mark a conflict.

#### Scenario: Renamed differently on both sides
- **WHEN** the user renames `Milch` to `Vollmilch` while another member renames it to `Hafermilch`
- **THEN** the next sync uploads nothing for the task and marks a conflict with both versions

### Requirement: Conflicts keep both versions
A task in conflict SHALL keep the local version and the server version until the user decides. Kombu SHALL NOT upload it, SHALL NOT overwrite either version, and SHALL keep the stored server version up to date on later syncs.

#### Scenario: Server changes again during a conflict
- **WHEN** a task is in conflict and another member changes it again on the server
- **THEN** the next sync updates the stored server version and keeps the local version

### Requirement: Resolving a task conflict
For a conflict, the user SHALL be able to keep the local version or take the server version. Keeping the local version SHALL make it a pending change based on the server version the user saw. Taking the server version SHALL replace the local version. A deletion conflict SHALL offer the same two choices.

#### Scenario: Keep mine
- **WHEN** the user keeps `Vollmilch` in a conflict with `Hafermilch`
- **THEN** the next sync uploads `Vollmilch`, unless the server version changed again in the meantime

#### Scenario: Deleted here, changed there
- **WHEN** the user deleted `Eier` offline while another member renamed it to `Bio-Eier`
- **THEN** the next sync deletes nothing and marks a conflict; taking the server version brings back `Bio-Eier`

### Requirement: Read-only lists
Kombu SHALL NOT offer to create, change or delete tasks in a list the account may only read. When the server refuses a write because a list became read-only, Kombu SHALL keep the local change pending, mark it as refused because the list is read-only, and continue with the other tasks.

#### Scenario: Sharing changed to read-only
- **WHEN** a list is shared read-only after the user changed a task in it offline
- **THEN** the next sync keeps the change pending and marked as read-only, the list is marked as not writable, and other lists sync normally

### Requirement: Lists gone from the account
When a chosen list is no longer among the account's task lists, for example because it was deleted or no longer shared, Kombu SHALL mark the list as gone and remove its tasks that have no pending change. Tasks with pending changes or conflicts SHALL stay until the user stops using the list.

#### Scenario: List unshared with pending changes
- **WHEN** the owner stops sharing `Einkauf` while the user has one pending change in it
- **THEN** the next sync marks `Einkauf` as gone and keeps that one task

### Requirement: Task sync triggers
Kombu SHALL sync the chosen task lists whenever it syncs recipes: when the app starts, shortly after a local change, when the user asks for it, and about every hour while a network is available. Only one sync SHALL run at a time. A problem with the recipe sync, such as a missing Cookbook app, SHALL NOT stop the task sync, and the reverse.

#### Scenario: Cookbook missing
- **WHEN** the Cookbook app is disabled on the server and a sync runs
- **THEN** the recipe sync reports the problem and the chosen task lists are still synced

### Requirement: Interrupted and failed task syncs
A sync that fails because of the network or the server SHALL NOT lose or half-apply any task, and Kombu SHALL retry later with increasing delays. When the server rejects the credentials, Kombu SHALL stop syncing and keep all local data, including pending changes.

#### Scenario: Rejected credentials
- **WHEN** the server answers the task sync with rejected credentials
- **THEN** Kombu stops syncing, keeps every local task and pending change, and does not retry with those credentials

#### Scenario: Network lost during a sync
- **WHEN** the network drops while a sync uploads tasks
- **THEN** every task is either fully updated or left as before, and pending changes stay pending

### Requirement: Task sync status
Kombu SHALL record the time of the last successful task sync and the current task sync problem, and SHALL count the pending changes and conflicts per list.

#### Scenario: Status after an offline sync attempt
- **WHEN** a sync runs without network while one task change is pending
- **THEN** the task sync status reports the network problem, the last successful time and one pending change

### Requirement: Local task data stays on the device
The local task lists, their tasks and the task sync state SHALL NOT be included in backups or device-to-device transfers, and SHALL be stored where the system does not delete them to free space.

#### Scenario: Backup
- **WHEN** the device makes a backup of Kombu's data
- **THEN** the backup contains no task list and no task

### Requirement: Several properties change in one step
A change to several properties of a task at once SHALL be stored on the device in one step, as one pending change, so that a sync uploads either all of them or none.

#### Scenario: Several properties in one step
- **WHEN** a sync is uploading while the user renames `Milch` to `Hafermilch` and changes its category in one edit
- **THEN** the sync uploads either the old task or the task with both changes, never only the new name

### Requirement: Due dates of chores merge to the later date
When the due date of a chore was changed differently on the device and on the server, and the change on the device came from ticking it off, the merge SHALL take the later due date instead of marking a conflict. Other properties SHALL merge as before.

#### Scenario: Ticked off on two phones
- **WHEN** the user ticks off a weekly chore on 5 May offline, while another member ticked it off on 6 May and uploaded it
- **THEN** the next sync uploads the user's completion, keeps the chore due on 13 May, and reports no conflict

#### Scenario: Due date edited on both sides
- **WHEN** the user moves the due date of a chore by hand to 1 June while another member moves it to 3 June
- **THEN** the next sync marks a conflict with both versions
