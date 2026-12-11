# Spec Delta

## ADDED Requirements

### Requirement: Links from outside never open a screen twice
A link from outside the app SHALL NOT put a second, equal screen on the back stack. Such links are a timer notification, shared text, a shared link and the result of a link import. When a timer notification opens cooking mode and the view of that recipe is on top, cooking mode SHALL open directly above it, without a second recipe view.

#### Scenario: Timer notification above the recipe view
- **WHEN** the user leaves cooking mode of a recipe while its timer runs, so that the recipe view is on top, and taps the timer's notification
- **THEN** cooking mode opens at the timer's step, and back from it returns to the recipe view and then to the recipe list

### Requirement: A recipe opened from outside has one view
A view of a recipe that a link from outside opens SHALL count as already on the back stack whatever its servings. A view of that recipe further down SHALL move to the top with its servings instead of being added again, and the recipe SHALL then have one view on the back stack.

#### Scenario: Link import of a recipe that is open below
- **WHEN** the recipe view of `Linsensuppe` is open, also with servings scaled from the meal plan, the user shares a link, and Cookbook's import of that link leads to `Linsensuppe`
- **THEN** the recipe view of `Linsensuppe` is on top once, and back returns to the screen that was below it before the import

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
