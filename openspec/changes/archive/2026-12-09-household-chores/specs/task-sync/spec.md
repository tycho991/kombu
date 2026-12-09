# Spec Delta

## MODIFIED Requirements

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

## ADDED Requirements

### Requirement: Due dates of chores merge to the later date
When the due date of a chore was changed differently on the device and on the server, and the change on the device came from ticking it off, the merge SHALL take the later due date instead of marking a conflict. Other properties SHALL merge as before.

#### Scenario: Ticked off on two phones
- **WHEN** the user ticks off a weekly chore on 5 May offline, while another member ticked it off on 6 May and uploaded it
- **THEN** the next sync uploads the user's completion, keeps the chore due on 13 May, and reports no conflict

#### Scenario: Due date edited on both sides
- **WHEN** the user moves the due date of a chore by hand to 1 June while another member moves it to 3 June
- **THEN** the next sync marks a conflict with both versions
