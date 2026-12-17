# navigation Specification

## Purpose

Makes every tap that moves between screens act on the screen it was made on, so that quick or repeated taps during a transition never stack, skip or close screens the user did not mean, and back always returns one step to where the user came from.

## Requirements

### Requirement: A tap opens a screen only from the screen on top
A tap that opens another screen SHALL open it only while the screen the tap was made on is the screen on top. A tap on a screen that is sliding or fading out, because another screen was just opened, closed or chosen in the area bar, SHALL open nothing. This SHALL hold for every screen the user opens by a tap, including recipes, the recipe editor, the link import, conflict views, categories, the plan calendar choice, cooking mode, "Sign in again" and the screens of the area menus.

#### Scenario: Double tap on a recipe
- **WHEN** the user taps a recipe in the recipe list twice in quick succession
- **THEN** the recipe view opens once, and back returns to the recipe list

#### Scenario: Tap on the area that is being left
- **WHEN** the user chooses the household in the area bar and, while the shopping list fades out, taps a conflicted item on it
- **THEN** no conflict view opens, and the household stays the screen on top

#### Scenario: Two different taps during a transition
- **WHEN** the user taps "Edit" in the recipe view and, while the editor slides in, taps "Cook"
- **THEN** only the editor opens, and back from it returns to the recipe view

### Requirement: Back closes only its own screen
A back arrow or close button inside a screen SHALL close that screen only while it is the screen on top. A second tap on it while it slides out SHALL do nothing. In particular it SHALL never close the screen below it or leave the app without a screen.

#### Scenario: Double tap on a back arrow
- **WHEN** the user opens "Manage lists" from the shopping list and taps its back arrow twice in quick succession
- **THEN** the shopping list is shown, and it stays open

#### Scenario: Back arrow of a screen above an area
- **WHEN** the user taps the back arrow of the settings screen twice in quick succession
- **THEN** the area the settings were opened from is shown

### Requirement: Switching areas from inside a screen
An action inside a screen that switches to another area, such as "Open list" or "Show in plan", SHALL switch only while that screen is on top. A tap on such an action while its screen fades out SHALL neither switch the area nor change the area used last.

#### Scenario: Open list from a fading plan
- **WHEN** the user chooses the recipes in the area bar and, while the plan fades out, taps "Open list" on it
- **THEN** the recipes stay the screen on top, and the recipes stay the area used last

#### Scenario: Open list from the plan on top
- **WHEN** the plan is the screen on top and the user taps "Open list"
- **THEN** the shopping list opens as the area, as before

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

### Requirement: A tap opens a screen of its own when an equal one is further down
When a tap asks for a screen that is already open further down the back stack, it SHALL open a screen of its own on top. That screen SHALL share no state with the screen further down. The screens further down SHALL stay where they are, in their order, with their state. The rule SHALL hold for every screen a tap opens, except a link import: an import of the same link further down starts afresh, as for a link shared again.

#### Scenario: Cook from a recipe view a link opened
- **WHEN** the view of `Linsensuppe` and its cooking mode at step 1 are open, a shared link leads to `Linsensuppe`, and the user taps "Cook" in the view the link opened
- **THEN** a cooking mode of its own opens on its overview, back from it returns to the view the link opened, back again returns to the earlier cooking mode at step 1, and back again returns to the earlier view

#### Scenario: Settings from a household a tag opened
- **WHEN** the settings are open above the shopping list, the user scans the tag of the room `Kitchen`, and taps "Settings" in the household area
- **THEN** the settings open above the household area, back returns to the household area with `Kitchen` open, back leaves the room as usual, back again returns to the earlier settings, and back again returns to the shopping list

#### Scenario: Edit from a recipe view a link opened
- **WHEN** the editor of `Linsensuppe` holds an unsaved name, a shared link leads to the view of `Linsensuppe` above it, and the user taps "Edit" there
- **THEN** a second editor of `Linsensuppe` opens, and back from it and from the view returns to the first editor with the unsaved name

### Requirement: Closing a screen closes only that screen
When a screen closes by itself or by its back arrow, for example after saving, cancelling or finishing, it SHALL close only itself. An equal screen further down SHALL stay open, with its state. A finished "Sign in again" is the exception: it SHALL close every "Sign in again" screen, because the login they ask for is accepted for all of them.

#### Scenario: Closing the upper of two cooking modes
- **WHEN** two cooking modes of `Linsensuppe` are on the back stack and the user closes the one on top
- **THEN** the screen below it is shown, and the cooking mode further down stays open at its step

#### Scenario: Saving the upper of two editors
- **WHEN** two editors of `Linsensuppe` are on the back stack and the user saves the one on top
- **THEN** only that editor closes, and the editor further down keeps its form; if both changed the same field, saving it later shows the usual collision question

#### Scenario: Signing in again on the upper of two sign-in screens
- **WHEN** "Sign in again" is open above the recipe list, a tag opens the household area above it, the user taps "Sign in again" there and signs in
- **THEN** both sign-in screens close, and back from the household area returns to the recipe list
