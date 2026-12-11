## ADDED Requirements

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
