## ADDED Requirements

### Requirement: Search field at the bottom
The search field of the recipe list SHALL sit at the bottom of the screen, directly above the navigation bar, and directly above the keyboard while the keyboard is open. The title, the filters and the sort order SHALL stay at the top, and the button for a new recipe SHALL stay above the search field.

#### Scenario: Search at the bottom
- **WHEN** the recipe list is open
- **THEN** the search field is shown below the recipes, directly above the navigation bar, the filters stay below the title, and "New recipe" is above the search field

#### Scenario: Searching above the keyboard
- **WHEN** the user taps into the search field and the keyboard opens
- **THEN** the field is shown directly above the keyboard, and the results above it can be scrolled

### Requirement: Cooking history
Kombu SHALL record on the device each time the cooking mode starts for a recipe, with the time. The cooking history SHALL NOT be uploaded, SHALL forget starts older than one year, and SHALL be deleted with the recipe or at logout.

#### Scenario: Cooking counts
- **WHEN** the user starts the cooking mode for `Linsensuppe`
- **THEN** the cooking history holds one start of `Linsensuppe` with the current time

### Requirement: Recipe suggestions
While the search field is focused, Kombu SHALL suggest up to eight recipes of the local copy in a list directly above the field, one name per row, and the list SHALL disappear when the field loses focus. With an empty field, it SHALL suggest the most likely recipes. A recipe's likelihood SHALL be the sum of:
- each meal of the plan calendar in the synced period that points to it;
- each start in the cooking history.

Each meal and start SHALL count half as much for every 30 days between its date and today, before or after. Recipes without any meal or start SHALL NOT be suggested for the empty field. While the user types, Kombu SHALL suggest the recipes whose name, or a word of it, starts with the typed text, ignoring case and accents: the most likely first, then alphabetically. Tapping a suggestion SHALL open the recipe. The list of recipes behind the suggestions SHALL keep filtering as the requirement "Search" describes. Screen readers SHALL announce the list as suggested recipes.

#### Scenario: Planned and cooked first
- **WHEN** `Linsensuppe` is planned for tomorrow and was cooked twice last month, `Pfannkuchen` was cooked once last week, and the user taps into the empty search field
- **THEN** the suggestions are `Linsensuppe` and then `Pfannkuchen`

#### Scenario: Nothing likely yet
- **WHEN** no recipe is planned or was cooked on the device, and the user taps into the empty search field
- **THEN** no suggestions are shown, and the recipe list stays as it is

#### Scenario: Matching a word
- **WHEN** the recipes `Rote Linsensuppe` and `Linzer Torte` exist and the user types `lin`
- **THEN** both are suggested, the more likely first, and alphabetically when neither is likely

#### Scenario: Opening from a suggestion
- **WHEN** the user taps the suggestion `Linsensuppe`
- **THEN** the recipe view of `Linsensuppe` opens
