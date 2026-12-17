## MODIFIED Requirements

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

## ADDED Requirements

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
