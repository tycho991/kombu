# input-bar Specification

## Purpose

Gives every area of the app the same input bar at the bottom of the screen, within thumb reach: one look for the shopping field, the recipe search and the plan's recipe field, and a place for the symbols of functions that are planned but not built yet.

## Requirements

### Requirement: Same input bar in every area
The recipe list, the plan, the shopping list and the household area SHALL show their bottom input field with the same look: a filled, fully rounded field without an underline, a symbol at its start, a hint while it is empty, and its actions at its end, with the same height and the same space around it in every area. Each area SHALL keep its own symbol, hint and actions. The suggestions of a field SHALL be shown as a list directly above it in every area.

#### Scenario: Same look in all areas
- **WHEN** the user opens the recipe list, the plan, a shopping list they may change and a chore list they may change, one after the other
- **THEN** each shows its bottom field with the same shape, height and space around it, directly above the navigation bar

#### Scenario: Own symbol and hint per area
- **WHEN** the fields are empty
- **THEN** the shopping field shows the add symbol and the hint to add an item, the recipe field shows the search symbol and the hint to search recipes, the plan field shows the hint to plan a recipe, and the household field shows the add symbol and the hint to add a chore

#### Scenario: The recipe search keeps its clear button
- **WHEN** the user has typed `lin` into the recipe field
- **THEN** the field shows a button that clears the search, at its end

### Requirement: Symbols of coming functions
The bottom field SHALL show a microphone for voice input in every area. The recipe list's field SHALL also show a link symbol for a recipe from a link and a camera for a recipe from a photo. The symbols SHALL be shown at the end of the field while it is empty, and SHALL give way to the field's own action while it holds text. Screen readers SHALL announce each symbol by the name of its function.

#### Scenario: Symbols in the recipe list
- **WHEN** the recipe field is empty
- **THEN** it shows the link symbol, the camera and the microphone at its end

#### Scenario: Microphone in the plan and the shopping list
- **WHEN** the plan field or the shopping field is empty
- **THEN** it shows the microphone at its end, and no link symbol or camera

#### Scenario: Typing makes room
- **WHEN** the user types `Milch` into the shopping field
- **THEN** the microphone gives way to the button that adds the item

#### Scenario: Names for screen readers
- **WHEN** a screen reader reads the empty recipe field
- **THEN** it announces the symbols as voice input, recipe from a link and recipe from a photo

### Requirement: Notice for a function that is not built yet
While the function of a symbol does not exist yet, tapping the symbol SHALL show a short notice that names the function and says that it is coming soon. The tap SHALL NOT change the text of the field.

#### Scenario: Tapping the microphone
- **WHEN** the user taps the microphone in the plan field
- **THEN** a short notice says that voice input is coming soon, and the field stays as it was

#### Scenario: Tapping the camera
- **WHEN** the user taps the camera in the recipe field
- **THEN** a short notice says that the recipe from a photo is coming soon

### Requirement: Link symbol
Tapping the link symbol in the recipe field SHALL put a single `http` or `https` link from the clipboard into the field and focus it, so that the field offers to get the recipe from it. When the clipboard holds no such link, the tap SHALL focus the field and show a short hint to paste a recipe link, and SHALL NOT show the notice for a function that is not built yet.

#### Scenario: Link in the clipboard
- **WHEN** the clipboard holds `https://example.org/rezepte/linsensuppe` and the user taps the link symbol
- **THEN** the field holds that link and is focused, and the offer to get the recipe from it is shown

#### Scenario: No link in the clipboard
- **WHEN** the clipboard holds ordinary text or nothing, and the user taps the link symbol
- **THEN** the field is focused, stays empty, and a short hint says to paste a recipe link
