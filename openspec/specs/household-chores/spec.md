# household-chores Specification

## Purpose

Lets the household plan its chores by need in Kombu, also without network: rooms with chores whose urgency grows with the time since they were last done, ticking them off with the person who did them, and a view of how the work is shared, all stored in a shared CalDAV task list that other apps can read.

## Requirements

### Requirement: Choosing the chore list
Kombu SHALL offer a screen to choose the chore list among the account's task lists, with name, color, the share symbol for shared lists (spec sharing, "Share symbol") and whether it may only be read, or to create a new one by name. Kombu SHALL use one chore list at a time and store the choice on the device. A list used for shopping SHALL be shown as such and SHALL NOT be offered.

#### Scenario: First open
- **WHEN** no chore list is chosen and the user opens the area "Household"
- **THEN** the area explains the chores and offers to choose or create a chore list

#### Scenario: Choosing a shared list
- **WHEN** the user chooses the list `Haushalt` that another account shares
- **THEN** the area "Household" shows the chores of `Haushalt` after the next sync, and the shopping list does not offer `Haushalt`

#### Scenario: A shopping list is not offered
- **WHEN** the user uses `Einkauf` as a shopping list and opens the chore list choice
- **THEN** `Einkauf` is shown as used for shopping and cannot be chosen

#### Scenario: Choosing offline
- **WHEN** the user opens the screen without network
- **THEN** Kombu says that the account's lists cannot be loaded, offers no new choice, and creates nothing

#### Scenario: Shared lists are marked
- **WHEN** the user opens the chore list choice with the list `Haushalt` shared by another account
- **THEN** `Haushalt` shows the share symbol and no text about sharing

### Requirement: Changing the chore list asks first
When the user chooses another chore list or stops using it, Kombu SHALL remove the local tasks of the old one. If it still has pending changes or conflicts, Kombu SHALL report their number and change the list only after the user confirms. The list on the server SHALL stay unchanged.

#### Scenario: Pending changes
- **WHEN** the user chooses another chore list while two ticks of the current one are not uploaded
- **THEN** Kombu reports two pending changes and keeps the current list until the user confirms

### Requirement: Chores in the task list
A chore SHALL be a task of the chore list with the property `X-KOMBU-INTERVAL`, `X-KOMBU-MONTHS` or `X-KOMBU-ANYTIME`. Its name SHALL be the summary, its room the first category, and its effort the property `X-KOMBU-EFFORT`. Kombu SHALL write no repeat rule. A task with none of these properties and without the completion marker SHALL be shown as a one-off task in its room.

#### Scenario: A chore from Kombu
- **WHEN** the user adds the chore `Wipe the hob` in the room `Kitchen` every 3 days with medium effort
- **THEN** the chore list holds a task with the summary `Wipe the hob`, the category `Kitchen`, `X-KOMBU-INTERVAL:P3D`, `X-KOMBU-EFFORT:2` and no `RRULE`

#### Scenario: A task from another app
- **WHEN** another member adds the task `Change the lamp` in the category `Hall` in Nextcloud Tasks
- **THEN** Kombu shows `Change the lamp` in the room `Hall` as a one-off task without urgency

#### Scenario: A task without a room
- **WHEN** a task of the chore list has no category
- **THEN** Kombu shows it in a room named for tasks without a room, at the end

#### Scenario: Unreadable months
- **WHEN** a chore has `X-KOMBU-MONTHS:13` and `X-KOMBU-INTERVAL:P1M`
- **THEN** Kombu ignores the months and plans the chore every month

### Requirement: Interval and due date
The interval of a chore SHALL be a number of days, weeks or months. Kombu SHALL keep the due date of a chore as an all-day `DUE`, so that other apps show when it is next due. A chore SHALL count as last done one interval before its due date.

#### Scenario: Weekly chore
- **WHEN** the chore `Hoover the hall` has the interval of one week and is done on 3 March
- **THEN** its `DUE` is the date 10 March and `X-KOMBU-INTERVAL` is `P1W`

#### Scenario: Monthly chore
- **WHEN** the chore `Descale the kettle` has the interval of one month and is done on 31 January of a year that is not a leap year
- **THEN** its `DUE` is 28 February

#### Scenario: Readable elsewhere
- **WHEN** the user opens the chore list in Nextcloud Tasks
- **THEN** each chore is an open task with its next due date

### Requirement: Chores on fixed months
A chore SHALL be able to be due in chosen calendar months instead of after an interval. It SHALL fall due on the first day of a chosen month. Kombu SHALL store the chosen months and, for older versions and other readers, an interval of the shortest gap in whole months between two chosen months, and it SHALL plan by the months only while the stored interval is that fallback or missing.

#### Scenario: Twice a year
- **WHEN** the user adds the chore `Swap jackets and shoes` in the months April and October on 9 December
- **THEN** the chore is due on 1 April, and the chore list holds `X-KOMBU-MONTHS:4,10` and `X-KOMBU-INTERVAL:P6M`

#### Scenario: Once a year
- **WHEN** the user chooses only the month March for a chore
- **THEN** the chore is due on the next 1 March and its fallback interval is `P12M`

#### Scenario: Readable elsewhere
- **WHEN** the user opens the chore list in Nextcloud Tasks
- **THEN** the chore on fixed months is an open task due on the first day of its next chosen month

#### Scenario: Changed by an older Kombu
- **WHEN** an older Kombu changes the interval of the chore with the months April and October from `P6M` to `P1W`
- **THEN** Kombu plans the chore every week

### Requirement: Due date after a chore on fixed months is done
When a chore on fixed months is done, the completion SHALL count for the chosen month whose first day is nearest to that day, the later one on a tie. The chore SHALL then be due on the first day of the next chosen month after that one.

#### Scenario: Done a little early
- **WHEN** the chore with the months April and October is done on 20 March
- **THEN** it counts for April and is due on 1 October

#### Scenario: Done late
- **WHEN** the chore with the months April and October is done on 15 April
- **THEN** it counts for April and is due on 1 October

#### Scenario: Done far between
- **WHEN** the chore with the months April and October is done on 10 July
- **THEN** it counts for October and is due on 1 April of the next year

### Requirement: Anytime chores
A chore SHALL be able to have no rhythm: an anytime chore has no due date, no urgency and no level, stays open when it is ticked off, and does not count towards a room's progress or its number of due chores. Kombu SHALL store it as an open task with the anytime marker and without `DUE`.

#### Scenario: Adding an anytime chore
- **WHEN** the user adds the chore `Clean the bin` in the room `Kitchen` as an anytime chore
- **THEN** the chore list holds an open task `Clean the bin` with `X-KOMBU-ANYTIME:1`, the category `Kitchen`, and neither `DUE` nor `X-KOMBU-INTERVAL`

#### Scenario: Readable elsewhere
- **WHEN** the user opens the chore list in Nextcloud Tasks
- **THEN** `Clean the bin` is an open task without a due date

#### Scenario: Made regular by an older Kombu
- **WHEN** an older Kombu gives the anytime chore `Clean the bin` the interval of one week
- **THEN** Kombu plans `Clean the bin` every week

### Requirement: Last done of an anytime chore
For an anytime chore, the room SHALL show the day of its newest completion entry, or that it was never done when it has none.

#### Scenario: Done before
- **WHEN** `Clean the bin` was ticked off on 2 May and 20 May
- **THEN** its row says that it was last done on 20 May

#### Scenario: Never done
- **WHEN** `Clean the bin` has no completion entry
- **THEN** its row says that it was never done

### Requirement: Urgency of a chore
The urgency of a chore SHALL be the days since it was last done divided by the days of its interval, counted in the device's time zone. For a chore on fixed months, the last done day SHALL be the first day of the latest chosen month before the month of its due date, and the interval SHALL run from there to the due date. Kombu SHALL show the urgency as a tile that fills with it and SHALL name its level: fine below 0.75, soon from 0.75, due from 1, and overdue from 1.5.

#### Scenario: Halfway
- **WHEN** a weekly chore was last done four days ago
- **THEN** its tile is filled to four sevenths and its level is fine

#### Scenario: Overdue
- **WHEN** a weekly chore was last done eleven days ago
- **THEN** its tile is filled completely and its level is overdue

#### Scenario: Fixed months
- **WHEN** a chore with the months April and October is due on 1 October and today is 1 July
- **THEN** its urgency is the 91 days since 1 April divided by the 183 days from 1 April to 1 October, and its level is fine

#### Scenario: A due date off the months
- **WHEN** an older Kombu set the due date of a chore with the months April and October to 15 October
- **THEN** its urgency runs from 1 April to 15 October

### Requirement: Rooms with progress
The area "Household" SHALL show the rooms of the chore list sorted by name, each with its number of due chores and a progress bar. Progress SHALL be the average over the room's chores with an urgency of one minus the urgency, at least zero. A room SHALL open to its chores with an urgency, the most urgent first, then its anytime chores by name, then its one-off tasks.

#### Scenario: Two rooms
- **WHEN** `Kitchen` has two chores with the urgencies 0.5 and 1.0, and `Bath` has one chore with 0.25
- **THEN** the area shows `Bath` at 75 % with no due chore and `Kitchen` at 25 % with one due chore

#### Scenario: Order in a room
- **WHEN** the user opens `Kitchen` with chores of urgency 0.2, 1.3 and 0.8, the anytime chores `Clean the bin` and `Air the larder`, and one one-off task
- **THEN** the chores appear as 1.3, 0.8, 0.2, followed by `Air the larder`, `Clean the bin` and the one-off task

#### Scenario: Anytime chores do not count
- **WHEN** `Kitchen` has one chore with the urgency 0.5 and one anytime chore
- **THEN** the area shows `Kitchen` at 50 % with no due chore

### Requirement: Ticking off a chore
Ticking off a chore SHALL record a completion by the signed-in person now, in one step and without network. It SHALL set the due date of a chore with an interval to today plus its interval, and of a chore on fixed months by the chosen months. An anytime chore SHALL stay open without a due date. For a few seconds Kombu SHALL offer to undo it, and undo SHALL remove the completion and restore the due date.

#### Scenario: Done
- **WHEN** the user ticks off the weekly chore `Clean the sink` on 5 May
- **THEN** its tile is empty, its due date is 12 May, and the next sync uploads the completion and the chore

#### Scenario: Undo
- **WHEN** the user ticks off `Clean the sink` and taps undo
- **THEN** the chore shows its earlier urgency and nothing of the tick is uploaded

#### Scenario: Ticking off a one-off task
- **WHEN** the user ticks off the one-off task `Change the lamp`
- **THEN** the task is completed, a completion by the user is recorded, and the task leaves the room

#### Scenario: Ticking off an anytime chore
- **WHEN** the user ticks off the anytime chore `Clean the bin` on 20 May
- **THEN** a completion by the user is recorded, the chore stays in its room without a due date, and its row says that it was last done on 20 May

#### Scenario: Ticking off a chore on fixed months
- **WHEN** the user ticks off the chore with the months April and October on 9 December
- **THEN** its due date is 1 April

### Requirement: Completion entries
Each completion SHALL be a completed task of the chore list with the chore's summary, the completion time, a `RELATED-TO` with the chore's unique id and the relation type sibling, the marker `X-KOMBU-DONE`, the chore's effort at that time, and the person who did it. Kombu SHALL NOT show completion entries as chores or tasks.

#### Scenario: Two people at once
- **WHEN** two members tick off `Clean the sink` on their own phones before either syncs
- **THEN** both completions are kept with their own person, the chore is due one interval after the later one, and no conflict is shown

#### Scenario: Readable elsewhere
- **WHEN** another member opens the chore list in Nextcloud Tasks
- **THEN** each completion is a completed task named like its chore, not a subtask of the chore

### Requirement: The person who did a chore
The person of a completion SHALL be the login name of the signed-in account, with its display name from the server, or the login name when the display name is unknown. Kombu SHALL show a person by the display name of their newest completion.

#### Scenario: Display name
- **WHEN** the account with the login name `alex` and the display name `Alex` ticks off a chore
- **THEN** the completion names the login name `alex` and the display name `Alex`

### Requirement: Chores done in other apps
When a sync brings a chore that another app marked completed, Kombu SHALL record a completion at that completion time without a known person, and SHALL open the chore again: a chore with an interval due that day plus its interval, a chore on fixed months due by its chosen months, and an anytime chore without a due date. Two devices doing so for the same completion SHALL leave one completion entry, and Kombu SHALL record none when an entry for that chore at that completion time already exists.

#### Scenario: Ticked off in Nextcloud Tasks
- **WHEN** another member completes `Water the plants` on 2 June in Nextcloud Tasks and the user's Kombu syncs
- **THEN** `Water the plants` is open again, due one interval after 2 June, and a completion by "another app" is recorded

#### Scenario: Two devices see it
- **WHEN** two devices with Kombu sync after the same completion in another app
- **THEN** the chore list holds one completion entry for it

#### Scenario: Ticked off by an older Kombu
- **WHEN** an older Kombu that shows the anytime chore `Clean the bin` as a one-off task ticks it off, completing it and recording its own completion entry, and the user's Kombu syncs
- **THEN** `Clean the bin` is open again without a due date, and the chore list holds only the older Kombu's completion entry for it

### Requirement: Adding a chore
The bottom field of the area SHALL add a chore: typing a name SHALL suggest chores of the starter catalog not yet in the list, and confirming SHALL open the chore sheet. In it the user SHALL set name, room and effort, and how the chore is planned: every number of days, weeks or months, in chosen months, or anytime. The user SHALL set when a chore with an interval or months is next due, by default one interval from today or the first day of the next chosen month.

#### Scenario: From a suggestion
- **WHEN** the user types `hob` and chooses the suggestion `Wipe the hob`
- **THEN** the chore sheet opens with the room, interval and effort of the catalog chore, and saving adds it

#### Scenario: Due now
- **WHEN** the user adds a chore and sets it as due today
- **THEN** its urgency is 1 and its level is due

#### Scenario: Months without a choice
- **WHEN** the user plans a chore in chosen months but chooses no month
- **THEN** the sheet does not save and asks for at least one month

#### Scenario: Anytime has no due date
- **WHEN** the user plans a chore as anytime
- **THEN** the sheet shows no due date to choose

### Requirement: Editing and deleting a chore
The user SHALL be able to change the name, room, effort, how the chore is planned and the next due date of a chore, and to delete it, without network. Deleting a chore SHALL keep its completion entries.

#### Scenario: Longer interval
- **WHEN** the user changes the interval of a chore last done today from one week to two weeks
- **THEN** its due date moves to two weeks from today

#### Scenario: Deleting keeps the history
- **WHEN** the user deletes `Clean the sink`, which was done twice last week
- **THEN** the chore is gone and the fairness view still counts the two completions

#### Scenario: From interval to anytime
- **WHEN** the user changes the weekly chore `Clean the bin` to anytime
- **THEN** its task loses `DUE` and `X-KOMBU-INTERVAL`, gains `X-KOMBU-ANYTIME:1`, and keeps its completion entries

#### Scenario: From anytime to months
- **WHEN** the user changes the anytime chore `Clean the bin` to the months January and July on 9 December
- **THEN** it is due on 1 January, with `X-KOMBU-MONTHS:1,7` and `X-KOMBU-INTERVAL:P6M`, and without the anytime marker

### Requirement: Renaming a room
The user SHALL be able to rename a room, which changes the first category of all its chores and one-off tasks in one step per task.

#### Scenario: Rename
- **WHEN** the user renames the room `Bath` with three chores to `Bathroom`
- **THEN** the three chores are in `Bathroom`, and the next sync uploads three changes

### Requirement: Starting from the catalog
When the chore list holds no chore, the area SHALL offer to start from the starter catalog: the user SHALL choose rooms, and Kombu SHALL add their chores with the catalog's interval and effort, each due half an interval from today, rounded up to a whole day.

#### Scenario: Two rooms from the catalog
- **WHEN** the user chooses `Kitchen` and `Bathroom` from the English catalog
- **THEN** the chore list holds the catalog chores of both rooms, and a weekly one among them is due in four days

### Requirement: Fairness view
The area SHALL offer a view of how the chores of the last 28 days were shared: for each person their completions and their share of the total effort, with light counting 1, medium 2 and heavy 3. Completions without a known person SHALL be shown together as "Other apps".

#### Scenario: Two people
- **WHEN** in the last 28 days Alex did three light chores and Sam did one heavy and one medium chore
- **THEN** the view shows Alex with 3 completions and 37.5 % and Sam with 2 completions and 62.5 %

#### Scenario: Older completions
- **WHEN** a completion is 29 days old
- **THEN** the view does not count it

### Requirement: Pruning completion entries
After a sync, Kombu SHALL delete the completion entries of the chore list that are older than one year, when the list may be written. Deleting an entry that is already gone SHALL count as done.

#### Scenario: Old entry
- **WHEN** the chore list holds a completion entry of 13 months ago
- **THEN** a sync deletes it on the server

### Requirement: Read-only and gone chore lists
Kombu SHALL NOT offer to add, tick off, change or delete chores in a chore list the account may only read, and SHALL show its chores and urgency. When the chore list is gone from the account, the area SHALL say so and offer to choose another list.

#### Scenario: Read-only list
- **WHEN** the chore list is shared read-only
- **THEN** the area shows the rooms and chores with urgency, without the field, tick-off or edit actions

### Requirement: Conflicts on chores
A chore in conflict SHALL be marked in its room, and opening it SHALL offer to keep the local version or take the server version, as for shopping items.

#### Scenario: Renamed on both sides
- **WHEN** the user renames `Clean the sink` to `Scrub the sink` while another member renames it to `Wash the sink`
- **THEN** after the next sync the chore is marked as a conflict, and the user can choose either name

### Requirement: Sync status of the household area
The area SHALL show the state of the sync of the chore list as a status light in its title bar, with the full status on tap, and SHALL sync when pulled down (spec sync-indicator). Every change SHALL lead to a sync shortly after when a network is available.

#### Scenario: Offline
- **WHEN** the user ticked off two chores without network
- **THEN** the light is yellow, and tapping it shows that the server cannot be reached and that two changes are pending

### Requirement: Refused chore edits are pointed out
When Kombu cannot store an edit of a chore because it is in conflict, the list can only be read or is gone, or the chore no longer exists, the area SHALL show a short notice that names the chore and the reason, and SHALL store nothing of the edit.

#### Scenario: Deleted elsewhere
- **WHEN** a sync removes `Clean the sink`, deleted by another member, while the user has its sheet open, and the user saves a new interval
- **THEN** a notice says that `Clean the sink` was not saved because it no longer exists

### Requirement: Due date relative to today
The tile of a chore with a due date SHALL give, after its level, the due date as days from today, as today or tomorrow, or as days ago, and SHALL show the level's word in the level's color.

#### Scenario: Upcoming
- **WHEN** a weekly chore was last done four days ago
- **THEN** its tile says `Fine · in 3 days · every week`

#### Scenario: Late
- **WHEN** a weekly chore was last done eleven days ago
- **THEN** its tile says `Overdue · 4 days ago · every week`

#### Scenario: Due today and tomorrow
- **WHEN** one weekly chore was last done seven days ago and another six days ago
- **THEN** the first says that it is due today and the second that it is due tomorrow

#### Scenario: In German
- **WHEN** the app language is German and a chore with the interval of 14 days was due 347 days ago
- **THEN** its tile says `Überfällig · seit 347 Tagen · alle 14 Tage`

### Requirement: Groups in a room
An open room SHALL group its chores, in the order of the requirement "Rooms with progress", under headings: "Due" for the levels due and overdue, with their number, "Upcoming" for fine and soon, "Anytime" for anytime chores and "One-off" for one-off tasks. A group without chores SHALL be left out.

#### Scenario: Groups in a room
- **WHEN** the user opens `Kitchen` with chores of urgency 0.2, 1.3, 1.6 and 0.8, and the anytime chore `Clean the bin`
- **THEN** the heading "Due" with the number 2 stands over 1.6 and 1.3, "Upcoming" over 0.8 and 0.2, and "Anytime" over `Clean the bin`, and there is no heading "One-off"

### Requirement: Swiping a chore to tick it off
In a room of a chore list that can be changed, swiping a chore's tile towards the end edge past a threshold and letting go SHALL tick the chore off at once, without a question. Before the threshold the tile SHALL go back on release and nothing is ticked off; past it, the revealed area SHALL say that letting go marks it done. A swipe towards the start edge SHALL do nothing. A chore in conflict SHALL NOT be swiped.

#### Scenario: Swiped past the threshold
- **WHEN** the user swipes `Clean the sink` to the right past the threshold and lets go
- **THEN** `Clean the sink` is ticked off and the undo offer appears

#### Scenario: Let go too early
- **WHEN** the user swipes `Clean the sink` a little to the right and lets go before the threshold
- **THEN** the tile goes back and nothing is ticked off

#### Scenario: Swiped to the left
- **WHEN** the user swipes `Clean the sink` to the left
- **THEN** the tile does not move and nothing is ticked off

#### Scenario: In conflict
- **WHEN** `Clean the sink` is in conflict and the user swipes it to the right
- **THEN** the tile does not move and nothing is ticked off

### Requirement: Ticking off without a swipe
Each chore that can be swiped SHALL also offer an accessibility action that names the chore and ticks it off. The sheet of an existing chore in a chore list that can be changed SHALL offer "Done", which ticks the chore off and closes the sheet. The room SHALL NOT show a separate check button on a chore.

#### Scenario: Accessibility action
- **WHEN** a screen reader user chooses the action "Mark “Clean the sink” as done" on its tile
- **THEN** `Clean the sink` is ticked off and the undo offer appears

#### Scenario: From the sheet
- **WHEN** the user taps `Clean the sink`, and taps "Done" in its sheet
- **THEN** the sheet closes, `Clean the sink` is ticked off and the undo offer appears

#### Scenario: Read-only list
- **WHEN** the chore list is shared read-only
- **THEN** its tiles cannot be swiped and offer no action to tick off

### Requirement: Swipe hint
The first time a room shows a chore that can be swiped, it SHALL show a hint above the chores that a swipe to the right ticks a chore off, with "OK". After "OK" the hint SHALL NOT be shown again on this device.

#### Scenario: First room
- **WHEN** the user opens a room with chores in a list that can be changed for the first time
- **THEN** the hint "Swipe right to tick off a chore" is shown above the chores

#### Scenario: Dismissed
- **WHEN** the user taps "OK" on the hint, and later opens any room again, also after restarting Kombu
- **THEN** no hint is shown

#### Scenario: Nothing to swipe
- **WHEN** the chore list is shared read-only
- **THEN** no hint is shown
