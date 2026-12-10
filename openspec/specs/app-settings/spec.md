# app-settings Specification

## Purpose

Gives the user one settings screen for the account and the app itself, reachable the same way from every area of Kombu.

## Requirements

### Requirement: Settings from every area
The top bar of every area (Recipes, Plan, Shopping, Household) SHALL offer an overflow menu at its right end. Its last entry SHALL be "Settings", which opens the settings screen. Back from the settings screen SHALL return to the area it was opened from.

#### Scenario: From the shopping list
- **WHEN** the shopping list is open and the user opens the overflow menu and chooses "Settings"
- **THEN** the settings screen opens, and back returns to the shopping list

#### Scenario: Every area
- **WHEN** the user opens the overflow menu in the area "Recipes", "Plan", "Shopping" or "Household"
- **THEN** the menu ends with "Settings"

#### Scenario: Before a list or calendar is chosen
- **WHEN** the user opens the area "Household" before a chore list is chosen
- **THEN** the overflow menu is still shown and offers "Settings"

### Requirement: Sections of the settings screen
The settings screen SHALL be titled "Settings". It SHALL show a section "Account" with the server address, the login name and the logout, followed by the section "App".

#### Scenario: Opening the settings
- **WHEN** the user opens the settings screen
- **THEN** it is titled "Settings", and the section "Account" shows the server address, the login name and the action to sign out, above the section "App"

#### Scenario: German
- **WHEN** the app language is German and the user opens the overflow menu
- **THEN** the entry and the screen title read `Einstellungen`

### Requirement: No account icon in the top bar
No top bar SHALL show a separate symbol for the account or the settings; the overflow menu SHALL be the only way to the settings screen.

#### Scenario: Recipe list
- **WHEN** the recipe list is open
- **THEN** its top bar shows the overflow menu and no account symbol
