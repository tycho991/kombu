# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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

### Requirement: Urgency of a chore
The urgency of a chore SHALL be the days since it was last done divided by the days of its interval, counted in the device's time zone. For a chore on fixed months, the last done day SHALL be the first day of the latest chosen month before the month of its due date, and the interval SHALL run from there to the due date. Kombu SHALL show the urgency as a bar that fills with it and SHALL name its level: fine below 0.75, soon from 0.75, due from 1, and overdue from 1.5.

#### Scenario: Halfway
- **WHEN** a weekly chore was last done four days ago
- **THEN** its bar is filled to four sevenths and its level is fine

#### Scenario: Overdue
- **WHEN** a weekly chore was last done eleven days ago
- **THEN** its bar is full and its level is overdue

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
- **THEN** its bar is empty, its due date is 12 May, and the next sync uploads the completion and the chore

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
