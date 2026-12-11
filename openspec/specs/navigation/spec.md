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
Links that open a screen from outside the app SHALL still open their screen whatever screen is on top. Such links are shared text, shared links and timer notifications.

#### Scenario: Timer notification during a transition
- **WHEN** the user taps a timer notification while a screen of Kombu slides in
- **THEN** cooking mode opens at the timer's step, as before
