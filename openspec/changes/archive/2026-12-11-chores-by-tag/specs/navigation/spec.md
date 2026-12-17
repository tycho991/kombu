## MODIFIED Requirements

### Requirement: Links from outside are not held back
Links that open a screen from outside the app SHALL still open their screen whatever screen is on top. Such links are shared text, shared links, timer notifications and scanned tags of chores and rooms.

#### Scenario: Timer notification during a transition
- **WHEN** the user taps a timer notification while a screen of Kombu slides in
- **THEN** cooking mode opens at the timer's step, as before

#### Scenario: Tag scanned during cooking
- **WHEN** cooking mode is on top and the user scans the tag of the chore `Clean the sink`
- **THEN** the household area opens above cooking mode and asks about `Clean the sink`, and back returns to cooking mode

### Requirement: Links from outside never open a screen twice
When the screen that a link from outside the app asks for is on top already, no second one SHALL open. Such links are a timer notification, shared text, a shared link, the result of a link import and a scanned tag of a chore or a room. A view of a recipe counts as on top whatever its servings. When a timer notification opens cooking mode and the view of its recipe is on top, cooking mode SHALL open directly above it, at the servings that view was opened with.

#### Scenario: Timer notification above the recipe view
- **WHEN** the user leaves cooking mode of a recipe while its timer runs, so that the recipe view is on top, and taps the timer's notification
- **THEN** cooking mode opens at the timer's step, and back from it returns to the recipe view and then to the recipe list

#### Scenario: Link import of the recipe on top
- **WHEN** the recipe view of `Linsensuppe` is on top, also with servings from the meal plan, the user shares a link, and Cookbook's import of that link leads to `Linsensuppe`
- **THEN** the recipe view of `Linsensuppe` is on top once, and back returns to the screen that was below it before the import

#### Scenario: Two tags scanned in the household area
- **WHEN** the household area is on top, the user scans the tag of `Clean the sink` and then the tag of the room `Kitchen`
- **THEN** the household area is on top once, with `Kitchen` open, and back leaves the room and then the area as usual
