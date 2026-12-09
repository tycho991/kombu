## ADDED Requirements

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
