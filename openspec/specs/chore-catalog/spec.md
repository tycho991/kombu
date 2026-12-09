# chore-catalog Specification

## Purpose

Kombu's own starter catalog of rooms and common household chores per language, each chore with an interval and an effort, so that a new household can start its chore list without typing every chore and the input field can suggest chores.

## Requirements

### Requirement: Catalog per language
Kombu SHALL bring a starter catalog of rooms and chores in German and in English, in its own wording. The app language SHALL choose the catalog: German for German, English for every other language. The catalog SHALL name no brands, no products and no other app.

#### Scenario: German app language
- **WHEN** the app language is German
- **THEN** the catalog has the rooms `Küche` and `Bad`

#### Scenario: Another app language
- **WHEN** the app language is French
- **THEN** Kombu uses the English catalog, which has the rooms `Kitchen` and `Bathroom`

### Requirement: Rooms and chores
Each catalog SHALL have at least eight rooms and at least five chores per room. Each chore SHALL belong to one room and have an interval of whole days, weeks or months and an effort of light, medium or heavy. Both catalogs SHALL have the same rooms and chores in the same order.

#### Scenario: A chore
- **WHEN** the English catalog is read
- **THEN** every chore has a name, a room, an interval of at least one day and an effort

#### Scenario: Same structure
- **WHEN** the German and the English catalog are compared
- **THEN** they have the same number of rooms, and each room has the same number of chores with the same intervals and efforts

### Requirement: Finding a catalog chore
Kombu SHALL find the catalog chores whose name contains every typed word at the start of one of its words, ignoring case, sorted by name. Chores whose name is already used in the chore list, ignoring case, SHALL be left out.

#### Scenario: Matching words
- **WHEN** the user types `wipe ho` in English
- **THEN** the catalog offers `Wipe the hob`

#### Scenario: Already in the list
- **WHEN** the chore list already has `wipe the hob` and the user types `hob`
- **THEN** the catalog does not offer `Wipe the hob`
