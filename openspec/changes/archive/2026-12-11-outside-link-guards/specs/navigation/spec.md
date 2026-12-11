# Spec Delta

## ADDED Requirements

### Requirement: Links from outside never open a screen twice
When the screen that a link from outside the app asks for is on top already, no second one SHALL open. Such links are a timer notification, shared text, a shared link and the result of a link import. A view of a recipe counts as on top whatever its servings. When a timer notification opens cooking mode and the view of its recipe is on top, cooking mode SHALL open directly above it, at the servings that view was opened with.

#### Scenario: Timer notification above the recipe view
- **WHEN** the user leaves cooking mode of a recipe while its timer runs, so that the recipe view is on top, and taps the timer's notification
- **THEN** cooking mode opens at the timer's step, and back from it returns to the recipe view and then to the recipe list

#### Scenario: Link import of the recipe on top
- **WHEN** the recipe view of `Linsensuppe` is on top, also with servings from the meal plan, the user shares a link, and Cookbook's import of that link leads to `Linsensuppe`
- **THEN** the recipe view of `Linsensuppe` is on top once, and back returns to the screen that was below it before the import

### Requirement: Links from outside leave the screens below in place
A screen that a link from outside the app opens SHALL be a screen of its own, which shares no state with an equal screen further down the back stack. The screens further down SHALL stay where they are, in their order, with their state.

#### Scenario: Link import of the recipe being cooked
- **WHEN** the view of `Linsensuppe` and its cooking mode above it are open, the user shares a link, and Cookbook's import of that link leads to `Linsensuppe`
- **THEN** a view of `Linsensuppe` opens on top, back from it returns to cooking mode, and back from cooking mode returns to the earlier view of `Linsensuppe`

### Requirement: Every shared draft opens its own editor
Every shared text, and every recipe draft a link import hands on, SHALL open an editor of its own. An earlier editor SHALL stay on the back stack with its edits, also when it was opened from the same text or link.

#### Scenario: Same text shared twice
- **WHEN** the user shares a recipe card to Kombu, edits the name in the editor, and shares the same card again
- **THEN** a second editor opens with the card's fields, and back from it returns to the first editor with the edited name

### Requirement: A link import that was left opens nothing
When a link import is no longer open, because the user cancelled it, went back from it or shared the same link again, its result SHALL open no screen and SHALL show no message. A recipe that Cookbook stored for such an import SHALL arrive with the next sync.

#### Scenario: Back while the page loads
- **WHEN** the user goes back from a link import while its page loads, and the recipe is read while the import slides out
- **THEN** no editor opens, and the screen the user went back to stays on top

#### Scenario: Cookbook stored the recipe
- **WHEN** the user goes back from a link import after Cookbook stored its recipe, but before the recipe view opened
- **THEN** no recipe view opens, and the recipe appears in the recipe list after the next sync
