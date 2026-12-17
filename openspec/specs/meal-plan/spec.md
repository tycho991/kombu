# meal-plan Specification

## Purpose

Lets the household plan which meal is eaten when: a week view with breakfast, lunch and dinner per day, kept in a calendar in the household's Nextcloud that all members share, with meals that are recipes at a chosen number of servings or free text.

## Requirements

### Requirement: Choosing the plan calendar
Kombu SHALL offer a screen to choose the plan calendar. It SHALL show the account's calendars for events from the server with name and color, the share symbol for shared calendars (spec sharing, "Share symbol"), and whether the account may only read them. The user SHALL be able to choose one of them or create a new one by name, which Kombu then uses. Kombu SHALL use one plan calendar at a time and store the choice on the device.

#### Scenario: First open
- **WHEN** no plan calendar is chosen and the user opens the area "Plan"
- **THEN** the area explains the plan and offers to choose or create a plan calendar

#### Scenario: Choosing a shared calendar
- **WHEN** the user chooses the calendar `Essensplan` that another account shares
- **THEN** the area "Plan" shows the meals of `Essensplan` after the next sync

#### Scenario: Creating a calendar
- **WHEN** the user creates the calendar `Essensplan` while online
- **THEN** the calendar exists in Nextcloud, Kombu uses it as the plan, and the week view opens empty

#### Scenario: Choosing offline
- **WHEN** the user opens the screen without network
- **THEN** Kombu says that the account's calendars cannot be loaded, offers no new choice, and creates nothing

#### Scenario: Shared calendars are marked
- **WHEN** the user opens the plan calendar choice with the own calendar `Essensplan` shared with another account
- **THEN** `Essensplan` shows the share symbol and no text about sharing

### Requirement: Changing the plan calendar asks first
When the user chooses another plan calendar or stops using the plan calendar, Kombu SHALL remove the local meals of the old one. If it still has pending changes or conflicts, Kombu SHALL report their number and change the calendar only after the user confirms. The calendar and its events on the server SHALL stay unchanged.

#### Scenario: Pending changes
- **WHEN** the user chooses another plan calendar while two meals of the current one are not uploaded
- **THEN** Kombu reports two pending changes and keeps the current calendar until the user confirms

### Requirement: Week view
The area "Plan" SHALL show one week at a time, starting on the first day of the week of the device's locale, and open on the current week with today marked. Each day SHALL show its all-day events and then the slots breakfast, lunch and dinner with their meals. The user SHALL be able to go to the previous and next week and back to the current week, within the synced period.

#### Scenario: Opening the plan
- **WHEN** the user opens the area "Plan" on a Wednesday with a German locale
- **THEN** the week from Monday to Sunday is shown and Wednesday is marked as today

#### Scenario: Next week
- **WHEN** the user goes to the next week
- **THEN** the seven days of the next week are shown with their meals

#### Scenario: Several meals in a slot
- **WHEN** the dinner of a day has the meals `Linsensuppe` and `Brot`
- **THEN** the dinner slot of that day shows both

### Requirement: Slot of an event
Kombu SHALL show each event that is not all-day in the slot of its start day whose time is nearest to the event's start, in the device's time zone. At equal distance, the earlier slot SHALL win. Events SHALL keep their stored times until the user moves them.

#### Scenario: Event from another app
- **WHEN** another app created the event `Brunch` from 10:30 to 12:00 and the slot times are 08:00, 12:30 and 18:30
- **THEN** the week view shows `Brunch` in the lunch slot, and its stored time stays 10:30 to 12:00

#### Scenario: All-day event
- **WHEN** the plan calendar has the all-day event `Grillfest` on Saturday
- **THEN** the week view shows `Grillfest` on Saturday above the slots

### Requirement: Slot times
The slot times SHALL be 08:00 for breakfast, 12:30 for lunch and 18:30 for dinner, each lasting 30 minutes, unless the plan calendar's description holds a line with other slot times. Kombu SHALL read that line on every sync, so that every member of the household uses the same times.

#### Scenario: Default times
- **WHEN** the description of the plan calendar holds no slot times
- **THEN** a new dinner is planned from 18:30 to 19:00

#### Scenario: Times set by another member
- **WHEN** the owner of the shared plan calendar set dinner to 19:00 in Kombu
- **THEN** after the next sync a new dinner on this device is planned from 19:00 to 19:30

### Requirement: Changing the slot times
When the account owns the plan calendar, Kombu SHALL let the user change the start time of each slot, in order breakfast before lunch before dinner. Kombu SHALL write the times into the calendar's description and keep its other text. This SHALL need the network. Existing meals SHALL keep their times. For a calendar the account does not own, Kombu SHALL show the times and say that only the owner may change them.

#### Scenario: Later dinner
- **WHEN** the owner changes dinner to 19:00 while online
- **THEN** the calendar's description holds the new times, its other text is unchanged, and meals already planned keep their times

#### Scenario: Shared calendar
- **WHEN** the plan calendar is shared by another account and the user opens the slot times
- **THEN** Kombu shows the times and says that only the owner may change them

#### Scenario: Offline
- **WHEN** the owner changes the slot times without network
- **THEN** Kombu keeps the old times and reports that the server cannot be reached

### Requirement: Adding a meal
Tapping a slot of a day SHALL open a sheet to add a meal there: a recipe found by searching the local recipes, or a free text. For a recipe, the servings SHALL be preset to the recipe's servings when it states them, and the user SHALL be able to change them. Kombu SHALL plan the meal at the slot's time on that day. This SHALL work without network.

#### Scenario: Planning a recipe
- **WHEN** the user taps dinner on Friday, searches `Linsen`, picks the recipe `Linsensuppe` for 4 servings and sets 6
- **THEN** Friday's dinner shows `Linsensuppe` with 6 servings, stored at once and uploaded with the next sync

#### Scenario: Free text
- **WHEN** the user taps lunch on Saturday and enters `Reste`
- **THEN** Saturday's lunch shows `Reste` without a recipe

#### Scenario: Recipe without servings
- **WHEN** the user picks a recipe that does not state its servings
- **THEN** the meal is planned without servings, and the user may set some

### Requirement: Changing and moving a meal
Tapping a meal SHALL show its details. The user SHALL be able to change its servings, change the title of a meal without recipe, and move it to another day or slot within the synced period. A moved meal SHALL get the time of its new slot. Each change SHALL be stored at once and work without network.

#### Scenario: Moving to Thursday
- **WHEN** the user moves `Linsensuppe` from Friday's dinner to Thursday's lunch
- **THEN** it is planned on Thursday from 12:30 to 13:00

#### Scenario: Changing servings
- **WHEN** the user changes the servings of `Linsensuppe` from 6 to 2
- **THEN** the meal shows 2 servings, and the change is uploaded with the next sync

### Requirement: Removing a meal
The user SHALL be able to remove a meal. The week view SHALL offer to undo the removal for a few seconds before it is stored as a pending change.

#### Scenario: Undo
- **WHEN** the user removes `Reste` and taps undo
- **THEN** `Reste` is back in its slot, and nothing is uploaded for it

### Requirement: Opening a meal's recipe
For a meal with a recipe, the details SHALL offer to open the recipe. The recipe view SHALL then show the meal's servings when both the recipe and the meal state servings, so that cooking mode and adding to the shopping list use them. When the recipe is not on the device, the details SHALL say so and show the meal's title.

#### Scenario: Cooking for six
- **WHEN** the meal `Linsensuppe` has 6 servings, the recipe states 4, and the user opens the recipe and starts cooking mode
- **THEN** the recipe view shows 6 servings, and cooking mode starts with 6 servings

#### Scenario: Recipe deleted
- **WHEN** the recipe of a meal was deleted from the Cookbook
- **THEN** the meal's details say that the recipe is not available and offer no recipe view

### Requirement: Planning from the recipe view
The recipe view SHALL offer to plan the recipe. The action SHALL ask for a day within the synced period and a slot, with today and dinner preset, and plan the recipe with the servings the view shows. Afterwards Kombu SHALL say where it was planned and offer to show the plan. Without a writable plan calendar, the action SHALL say so and offer to choose one.

#### Scenario: Plan for Sunday
- **WHEN** the user shows `Pfannkuchen` at 3 servings and plans it for Sunday's breakfast
- **THEN** Sunday's breakfast shows `Pfannkuchen` with 3 servings, and a message offers to show the plan

#### Scenario: No plan calendar
- **WHEN** no plan calendar is chosen and the user chooses to plan a recipe
- **THEN** Kombu says that there is no plan calendar yet and offers to choose one

### Requirement: Events from other apps
Kombu SHALL show every event of the plan calendar in the week view with its summary and, if any, its servings. An event without recipe SHALL be treated as a meal without recipe. A recurring event SHALL be shown on each of its days in the synced period, marked as recurring, and SHALL NOT be changed, moved or removed in Kombu.

#### Scenario: Recurring event
- **WHEN** another app created the weekly event `Pizza` on Fridays at 19:00
- **THEN** each Friday's dinner shows `Pizza` marked as recurring, and its details offer no change

### Requirement: Read-only and gone plan calendars
For a plan calendar the account may only read, the week view SHALL say so and SHALL NOT offer to add, change, move or remove meals. For a plan calendar no longer among the account's calendars, it SHALL say so and offer to choose another. Meals whose change the server refused SHALL be marked as not uploaded.

#### Scenario: Shared read-only
- **WHEN** the plan calendar is shared read-only
- **THEN** the meals are shown, tapping a slot adds nothing, and a notice says that the plan can only be read

#### Scenario: Calendar no longer shared
- **WHEN** the owner stops sharing the plan calendar
- **THEN** after the next sync the plan says that the calendar is gone and offers to choose another

### Requirement: Conflicts on meals
A meal in conflict SHALL be marked in the week view. Tapping it SHALL show the user's version and the server's version of its title, day and slot, servings and recipe, and offer "Keep mine" and "Take the server's". For a meal removed on one side and changed on the other, the view SHALL say which side removed it and offer the same two choices.

#### Scenario: Moved on both sides
- **WHEN** this device moved `Linsensuppe` to Thursday and another member moved it to Saturday
- **THEN** the meal is marked, and its conflict view shows Thursday and Saturday with both choices

### Requirement: Sync status of the plan
The week view SHALL show the state of the meal sync as a status light in its title bar, with the full status on tap, and SHALL sync when pulled down (spec sync-indicator). Every change the user makes SHALL lead to a sync shortly after when a network is available.

#### Scenario: Planned offline
- **WHEN** the user planned two meals without network
- **THEN** the light is yellow, and tapping it shows that two changes are pending

### Requirement: Refused meal edits are pointed out
When Kombu cannot store an edit of a meal because the meal is in conflict, the plan calendar can now only be read or is gone, or the meal no longer exists, the plan SHALL show a short notice that names the meal and the reason. Nothing of the refused edit SHALL be stored.

#### Scenario: Meal gone while its details are open
- **WHEN** a sync removes `Reste`, removed by another member, while the user has its details open, and the user then saves new servings
- **THEN** a notice says that `Reste` was not saved because it no longer exists

### Requirement: Recipe field at the bottom of the plan
On a plan the user may change, the plan SHALL show an input field for planning a recipe at the bottom of the screen, directly above the navigation bar, and directly above the keyboard while it is open. Tapping into the empty field SHALL suggest the most likely recipes, ranked as in the recipe list's suggestions; while the user types, it SHALL suggest the recipes whose name matches. Without a writable plan calendar, the field SHALL NOT be shown.

#### Scenario: Field at the bottom of the plan
- **WHEN** the user opens a plan they may change
- **THEN** the field for planning a recipe is shown below the week, directly above the navigation bar

#### Scenario: Likely recipes
- **WHEN** `Linsensuppe` is planned for tomorrow, `Pfannkuchen` was cooked a week ago, and the user taps into the empty field
- **THEN** a list directly above the field suggests `Linsensuppe` and `Pfannkuchen`

#### Scenario: Matching recipes
- **WHEN** the user types `lin` and the recipes `Rote Linsensuppe`, `Linzer Torte` and `Pfannkuchen` exist
- **THEN** the suggestions are `Linzer Torte` and `Rote Linsensuppe`

#### Scenario: Read-only plan
- **WHEN** the plan calendar is read-only
- **THEN** the plan shows no field for planning a recipe

### Requirement: Planning a suggestion
Tapping a suggestion of the plan's field SHALL ask for a day within the synced period and a slot, with today and dinner preset, and plan the recipe with the servings the recipe states. Afterwards Kombu SHALL empty the field, say where the recipe was planned, and offer to show that day's week.

#### Scenario: Planning a suggestion
- **WHEN** the user taps the suggestion `Pfannkuchen`, which states 4 servings, and chooses Sunday's breakfast
- **THEN** Sunday's breakfast shows `Pfannkuchen` with 4 servings, the field is empty, and a message says where it was planned and offers to show it

#### Scenario: Showing the planned week
- **WHEN** the user plans a recipe for a day of next week and chooses to show it in the message
- **THEN** the week view shows next week
