# recipe-import Specification

## Purpose

Turns recipe text shared from another app, above all an AI assistant's recipe card, into the fields of a new recipe and opens it in the editor for review, so that a recipe written elsewhere reaches the Cookbook without typing it again and without being saved unseen.

## Requirements

### Requirement: Share target
Kombu SHALL accept plain text shared from other apps. A shared text SHALL open the editor for a new recipe, filled in from the text. Nothing SHALL be stored until the user saves. A text shared while no account is signed in SHALL open the editor after the user has signed in.

#### Scenario: Share a recipe card
- **WHEN** the user shares a recipe card from the assistant app to Kombu
- **THEN** the editor for a new recipe opens with the card's fields filled in, and no recipe is stored yet

#### Scenario: Signed out
- **WHEN** the user shares a recipe to Kombu while signed out and then signs in
- **THEN** the editor opens with the shared recipe

### Requirement: Recipe card
A recipe card SHALL be read as follows: its first non-blank line is the name; the text up to the first section heading is the description; the lines of the `ZUTATEN` or `INGREDIENTS` section are ingredient lines; the numbered lines of the `SCHRITTE` or `STEPS` section are steps; the `NOTIZEN` or `NOTES` section is left out. Section headings SHALL be recognised in any letter case and with a trailing colon.

#### Scenario: German card
- **WHEN** a card has the title `Linsensuppe`, a description, five lines under `ZUTATEN`, three numbered steps under `SCHRITTE` and a `NOTIZEN` section
- **THEN** the draft has the name `Linsensuppe`, the description, five ingredient lines, three steps and nothing from the notes

#### Scenario: English card
- **WHEN** a card uses the headings `INGREDIENTS`, `STEPS` and `NOTES`
- **THEN** it is read the same way

### Requirement: Metadata line
A description that starts with a metadata line in square brackets SHALL fill servings, category, keywords and the three times from it, and the line SHALL NOT remain in the description. Fields SHALL be separated by `·`. German keys `Portionen`, `Kategorie`, `Stichwörter`, `Vorbereitung`, `Zubereitung`, `Gesamt` and English keys `Servings`, `Category`, `Keywords`, `Prep`, `Cook`, `Total` SHALL be recognised; other keys SHALL be ignored.

#### Scenario: All fields
- **WHEN** the description starts with `[Portionen: 2 · Kategorie: Hauptgericht · Stichwörter: italienisch, hähnchen · Vorbereitung: 15 Min. · Zubereitung: 21 Min. · Gesamt: 41 Min.]`
- **THEN** the draft has 2 servings, the category `Hauptgericht`, the keywords `italienisch` and `hähnchen`, and the times 15, 21 and 41 minutes, and the description starts after the bracket

#### Scenario: Times in the timer format
- **WHEN** the metadata line has `Vorbereitung: 45 Sek. · Gesamt: 1h, 5 Min.`
- **THEN** the preparation time is 1 minute, as times are whole minutes of at least one, and the total time is 1 hour 5 minutes

#### Scenario: Servings with a unit
- **WHEN** the metadata line has `Portionen: 12 Pizzen`
- **THEN** the draft has 12 servings

#### Scenario: Unreadable value
- **WHEN** the metadata line has `Portionen: einige`
- **THEN** the servings stay empty and the other fields are read

### Requirement: Ingredient lines from a card
Each non-blank line of the ingredient section SHALL become one ingredient line without its bullet (`•`, `-`, `*`, `–`) and the space after it. The rest of the line SHALL be kept as written. A line without a bullet that ends with a colon SHALL be kept as a section heading.

#### Scenario: Bullet removed
- **WHEN** the ingredient section has `• 50 g Parmesan, fein gerieben`
- **THEN** the ingredient line is `50 g Parmesan, fein gerieben`

#### Scenario: Heading kept
- **WHEN** the ingredient section has `Für die Soße:` followed by bulleted lines
- **THEN** the ingredient lines contain the heading `Für die Soße:` before them

### Requirement: Steps from a card
Each numbered line of the step section (`1.` or `1)`) SHALL start a step without its number. An unnumbered line SHALL continue the step before it. A timer mark `⏱` followed by a duration SHALL be replaced by the duration in brackets, also when it stands on its own line after a step.

#### Scenario: Timer mark at the end
- **WHEN** a step reads `4. Den Ofen auf 200 °C vorheizen. ⏱ 3 Min.`
- **THEN** the step is `Den Ofen auf 200 °C vorheizen. (3 Min.)`

#### Scenario: Timer mark on its own line
- **WHEN** the step `2. Den Teig gehen lassen.` is followed by the line `⏱ 1 Std., 30 Min.`
- **THEN** the step is `Den Teig gehen lassen. (1 Std., 30 Min.)`

#### Scenario: Continued step
- **WHEN** step 3 is followed by an unnumbered line `Dabei ständig rühren.`
- **THEN** that line is part of step 3

### Requirement: Text without a recipe card
Text without the card's section headings SHALL still yield a draft: the first non-blank line as the name, lines with a bullet or starting with a quantity as ingredient lines, numbered lines as steps, and the remaining lines before the first ingredient or step as the description. Servings SHALL come from a phrase such as `für 4 Personen`, `4 Portionen`, `serves 4` or `4 servings` anywhere in the text.

#### Scenario: Plain answer
- **WHEN** the shared text is `Pfannkuchen`, a sentence, the lines `250 g Mehl` and `2 Eier`, and the lines `1. Alles verrühren.` and `2. Ausbacken.`
- **THEN** the draft has the name `Pfannkuchen`, the sentence as description, two ingredient lines and two steps

#### Scenario: Servings phrase
- **WHEN** a text without metadata line contains `Für 4 Personen`
- **THEN** the draft has 4 servings

### Requirement: Import notes in the editor
The editor of an imported recipe SHALL say that the recipe was imported and should be checked before saving. It SHALL also say when no servings were found and when notes were left out. The notes SHALL disappear once the user saves or discards the recipe.

#### Scenario: No servings found
- **WHEN** the user shares a text without servings
- **THEN** the editor says that it found no servings and the servings field is empty

#### Scenario: Notes left out
- **WHEN** the shared card has a `NOTIZEN` section
- **THEN** the editor says that the notes were not imported

#### Scenario: Not a recipe
- **WHEN** the user shares a text without ingredients and steps, such as a single sentence
- **THEN** the editor opens with that sentence as the name and says that little was recognised
