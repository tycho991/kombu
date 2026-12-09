# meal-sync Specification

## Purpose

Keeps the plan calendar's meals on the device and syncs them both ways with the user's Nextcloud: the plan can be read and changed without network, changes from other household members arrive on every sync, and concurrent changes to the same meal are merged where both survive and left to the user where they collide.

## Requirements

### Requirement: Synced period
Kombu SHALL sync the events of the plan calendar that overlap the period from 8 weeks before the start of the current week to 26 weeks after it. Events that leave the period as time passes SHALL be removed from the device when they have no pending change or conflict.

#### Scenario: Old meals
- **WHEN** a meal lies 9 weeks in the past and has no pending change
- **THEN** after the next sync it is no longer on the device, and it stays unchanged on the server

#### Scenario: Far ahead
- **WHEN** another member plans a meal 30 weeks ahead
- **THEN** Kombu does not download it until it enters the synced period

### Requirement: Complete local copy of the plan
After a successful sync, Kombu SHALL hold every event of the plan calendar in the synced period on the device, with all its content. Reading the plan SHALL NOT need the network.

#### Scenario: Reading offline
- **WHEN** the device has no network after a successful sync
- **THEN** every meal of the synced period is shown in the week view

### Requirement: Offline editing of meals
Kombu SHALL store each added, changed, moved or removed meal on the device at once and mark it as pending until it is uploaded. A meal SHALL have at most one pending change, which reflects its latest local state. A meal added and removed before it was uploaded SHALL leave nothing to upload.

#### Scenario: Added and removed offline
- **WHEN** the user plans `Reste` offline and removes it again before a sync
- **THEN** the next sync sends nothing for `Reste`

### Requirement: Unused event content is kept
When Kombu uploads a changed meal, it SHALL send the last synced version with only the properties the user changed in Kombu replaced. Every other property, parameter and component SHALL survive unchanged. Moving a meal SHALL keep its duration as stored for an event from another app.

#### Scenario: Reminder survives a move
- **WHEN** an event created in Nextcloud Calendar has a reminder and the user moves it to another day in Kombu
- **THEN** the uploaded event is on the new day and still has the reminder

### Requirement: Server changes are downloaded
On each sync, Kombu SHALL check the plan calendar for changes. When its change tag is unchanged since the last sync and the synced period has not moved, Kombu SHALL NOT download its events again. Otherwise Kombu SHALL download the events that are new or whose version changed, and update the calendar's name, color, description, slot times and whether it may be written.

#### Scenario: Another member plans a meal
- **WHEN** another member adds `Linsensuppe` to Friday in Nextcloud Calendar
- **THEN** after the next sync Friday shows `Linsensuppe` in Kombu

#### Scenario: Unchanged calendar
- **WHEN** nothing changed in the plan calendar since the last sync on the same day
- **THEN** the sync downloads no event

### Requirement: Server deletions of meals
When a meal Kombu has synced is no longer on the server, Kombu SHALL remove it locally if it has no pending change. If it has a pending change, Kombu SHALL keep the local version and mark a conflict.

#### Scenario: Removed elsewhere, changed here
- **WHEN** another member removes `Linsensuppe` while the user changed its servings offline
- **THEN** the next sync keeps the meal locally as a conflict and uploads nothing for it

### Requirement: Pending meal changes are uploaded without overwriting
On each sync Kombu SHALL upload every pending change of the plan: create new events, change changed ones and delete removed ones. It SHALL write an event only if the server still holds the version Kombu last synced, and create one only if no event exists at its address. After a successful upload, the server's resulting version SHALL become the new synced version.

#### Scenario: Upload after going online
- **WHEN** the user planned two meals and moved one offline, and the network returns
- **THEN** the next sync uploads all three changes and none of them is pending afterwards

### Requirement: Concurrent meal changes are merged per property
When the server holds a newer version of a meal with a pending change, Kombu SHALL compare both versions with the last synced version for the title, the time, the servings and the recipe. A property changed on one side only SHALL take that side's value, and one changed identically on both sides SHALL take that value. Kombu SHALL upload the merged event, guarded by the server version it merged with.

#### Scenario: Servings here, moved there
- **WHEN** the user changes the servings of `Linsensuppe` offline while another member moves it to Saturday
- **THEN** the next sync uploads the meal on Saturday with the new servings and reports no conflict

### Requirement: Colliding meal changes become conflicts
When the same property of a meal was changed differently on the device and on the server, Kombu SHALL NOT upload the meal and SHALL mark a conflict. A conflict SHALL keep the local and the server version until the user decides, and later syncs SHALL keep the stored server version up to date.

#### Scenario: Different servings
- **WHEN** the user sets 2 servings while another member sets 6
- **THEN** the next sync uploads nothing for the meal and marks a conflict with both versions

### Requirement: Resolving a meal conflict
For a meal conflict, the user SHALL be able to keep the local version or take the server version. Keeping the local version SHALL make it a pending change based on the server version the user saw. Taking the server version SHALL replace the local version. A removal conflict SHALL offer the same two choices.

#### Scenario: Keep mine
- **WHEN** the user keeps 2 servings in a conflict with 6
- **THEN** the next sync uploads 2 servings, unless the server version changed again in the meantime

### Requirement: Refused writes to the plan
When the server refuses a write because the plan calendar became read-only, Kombu SHALL keep the local change pending, mark it as refused, mark the calendar as not writable, and continue with the other meals. When the plan calendar is no longer among the account's calendars, Kombu SHALL mark it as gone and remove its meals that have no pending change or conflict.

#### Scenario: Sharing changed to read-only
- **WHEN** the plan calendar is shared read-only after the user moved a meal offline
- **THEN** the next sync keeps the move pending and marked as refused, and the calendar is marked as not writable

### Requirement: Meal sync triggers
Kombu SHALL sync the plan calendar whenever it syncs recipes and task lists: when the app starts, shortly after a local change, when the user asks for it, and about every hour while a network is available. Only one sync SHALL run at a time. A problem with the recipe or task sync SHALL NOT stop the meal sync, and the reverse.

#### Scenario: Cookbook missing
- **WHEN** the Cookbook app is disabled on the server and a sync runs
- **THEN** the recipe sync reports the problem and the plan calendar is still synced

### Requirement: Interrupted and failed meal syncs
A sync that fails because of the network or the server SHALL NOT lose or half-apply any meal, and Kombu SHALL retry later with increasing delays. When the server rejects the credentials, Kombu SHALL stop syncing and keep all local meals, including pending changes.

#### Scenario: Network lost during a sync
- **WHEN** the network drops while a sync uploads meals
- **THEN** every meal is either fully updated or left as before, and pending changes stay pending

### Requirement: Meal sync status
Kombu SHALL record the time of the last successful meal sync and the current meal sync problem, and SHALL count the pending changes and conflicts of the plan.

#### Scenario: Status after an offline sync attempt
- **WHEN** a sync runs without network while one meal change is pending
- **THEN** the meal sync status reports the network problem, the last successful time and one pending change

### Requirement: Local meal data stays on the device
The local plan calendar, its meals and the meal sync state SHALL NOT be included in backups or device-to-device transfers, and SHALL be stored where the system does not delete them to free space.

#### Scenario: Backup
- **WHEN** the device makes a backup of Kombu's data
- **THEN** the backup contains no meal

### Requirement: Several meal properties change in one step
A change to several properties of a meal at once, such as moving it and changing its servings, SHALL be stored on the device in one step, as one pending change, so that a sync uploads either all of them or none.

#### Scenario: Move and servings in one edit
- **WHEN** a sync is uploading while the user moves a meal and changes its servings in one edit
- **THEN** the sync uploads either the old meal or the meal with both changes, never only one of them
