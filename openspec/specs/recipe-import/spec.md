# recipe-import Specification

## Purpose

Turns recipe text shared from another app, above all an AI assistant's recipe card, into the fields of a new recipe and opens it in the editor for review, so that a recipe written elsewhere reaches the Cookbook without typing it again and without being saved unseen.

## Requirements

### Requirement: Share target
Kombu SHALL accept plain text shared from other apps. A shared text SHALL open the editor for a new recipe, filled in from the text. A shared text that is a link, as the requirement "Shared link" describes, SHALL start the link import instead. Nothing SHALL be stored until the user saves. A text shared while no account is signed in SHALL open the editor, or start the link import, after the user has signed in.

#### Scenario: Share a recipe card
- **WHEN** the user shares a recipe card from the assistant app to Kombu
- **THEN** the editor for a new recipe opens with the card's fields filled in, and no recipe is stored yet

#### Scenario: Signed out
- **WHEN** the user shares a recipe to Kombu while signed out and then signs in
- **THEN** the editor opens with the shared recipe

#### Scenario: Share a link
- **WHEN** the user shares a recipe page from the browser to Kombu
- **THEN** the link import starts for the page's link, and the card reader is not used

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

### Requirement: Shared link
A shared text SHALL count as a link when, without surrounding blank space, it is a single `http` or `https` link, or at most two lines of which one is such a link and the other has no link, as browsers share a page's title and address. Any other text, including a recipe card that contains links, SHALL be read as recipe text.

#### Scenario: Only a link
- **WHEN** the shared text is `https://example.org/rezepte/linsensuppe`
- **THEN** it counts as a link to that address

#### Scenario: Title and link
- **WHEN** the shared text is `Linsensuppe – Beispielseite` on one line and `https://example.org/rezepte/linsensuppe` on the next
- **THEN** it counts as a link to that address

#### Scenario: Card with a link
- **WHEN** the shared text is a recipe card whose notes contain a link
- **THEN** it is read as a recipe card

### Requirement: Loading a recipe page
For a link, Kombu SHALL load the page over HTTPS, trying an `http` link as `https`. It SHALL send no account data and no cookies, and SHALL stop when the page is not HTML, is larger than 2 MB or takes longer than 20 seconds. While the page loads, Kombu SHALL show that it is loading the recipe and SHALL let the user cancel.

#### Scenario: Loading
- **WHEN** the link import starts for a page that answers slowly
- **THEN** Kombu shows that it is loading the recipe from the page's host, with a button to cancel

#### Scenario: Too large
- **WHEN** the page is larger than 2 MB
- **THEN** Kombu stops loading and treats the page as one it cannot read

#### Scenario: Plain http link
- **WHEN** the link is `http://example.org/rezept`
- **THEN** Kombu loads `https://example.org/rezept`

### Requirement: Recipe from schema.org data
Kombu SHALL read a recipe from the page's JSON-LD blocks: the first object of type `Recipe`, also inside `@graph` or a list, and also when its type is a list that contains `Recipe`. It SHALL open the editor for a new recipe with the fields the requirement "Fields from a recipe page" lists. Nothing SHALL be stored until the user saves.

#### Scenario: Recipe page
- **WHEN** the page has a JSON-LD `Recipe` with a name, five ingredients and three steps
- **THEN** the editor for a new recipe opens with that name, the five ingredient lines and the three steps, and no recipe is stored yet

#### Scenario: Recipe inside a graph
- **WHEN** the page's JSON-LD has an `@graph` with a `WebPage`, an `Organization` and a `Recipe`
- **THEN** the recipe is read from the `Recipe`

#### Scenario: Two recipes
- **WHEN** the page has two JSON-LD `Recipe` objects
- **THEN** the first is read

### Requirement: Fields from a recipe page
The draft SHALL take name, description, ingredients, steps, servings, preparation, cooking and total time, category, keywords and the page's link as source. Steps SHALL be read from text, `HowToStep` and the steps of a `HowToSection`, whose name SHALL start its first step. Servings SHALL be the first number of the yield. Times SHALL be read as ISO 8601 durations. HTML tags SHALL be removed from texts and HTML entities decoded.

#### Scenario: Steps in sections
- **WHEN** the instructions are a `HowToSection` `Teig` with two `HowToStep` objects and a `HowToSection` `Füllung` with one
- **THEN** the draft has three steps, and the first starts with `Teig` and the third with `Füllung`

#### Scenario: Yield as text
- **WHEN** the yield is `4 Portionen` or the list `["4", "4 Portionen"]`
- **THEN** the draft has 4 servings

#### Scenario: Times and keywords
- **WHEN** the recipe has `prepTime` `PT15M`, `cookTime` `PT1H` and the keywords `vegetarisch, schnell`
- **THEN** the draft has 15 minutes preparation, 1 hour cooking and the keywords `vegetarisch` and `schnell`

#### Scenario: Markup in a text
- **WHEN** a step is `Mehl &amp; Zucker <b>gut</b> verrühren.`
- **THEN** the step is `Mehl & Zucker gut verrühren.`

#### Scenario: Source link
- **WHEN** the recipe is read from `https://example.org/rezepte/linsensuppe`
- **THEN** the draft's source link is that address

### Requirement: Image of an imported recipe
When the recipe page names an image as text, a list or an `ImageObject` with an `http` or `https` address, the imported recipe SHALL keep the first such address as its image. Cookbook SHALL take the image over when the saved recipe is stored on the server, and the recipe SHALL then show it like any other recipe image.

#### Scenario: Image object
- **WHEN** the recipe's image is an `ImageObject` with the address `https://example.org/bilder/linsensuppe.jpg`
- **THEN** the imported recipe, once saved and synced, shows that image

#### Scenario: No image
- **WHEN** the recipe names no image
- **THEN** the recipe is saved without an image

### Requirement: Page without a readable recipe
When the page cannot be loaded, is too large, is not HTML or has no JSON-LD `Recipe`, Kombu SHALL say which of these happened. It SHALL offer to let Cookbook import the link on the server, and SHALL let the user cancel. When the device is offline, it SHALL say so and SHALL NOT offer the import through Cookbook.

#### Scenario: No recipe data
- **WHEN** the page loads but has no JSON-LD `Recipe`
- **THEN** Kombu says that it found no recipe on the page, and offers the import through Cookbook and cancelling

#### Scenario: Offline
- **WHEN** the link import starts while the device is offline
- **THEN** Kombu says that the page cannot be loaded offline, and offers no import through Cookbook

### Requirement: Import through Cookbook
When the user chooses the import through Cookbook, Kombu SHALL ask Cookbook to import the link, sync, and open the new recipe's view. When Cookbook already has a recipe of that name, Kombu SHALL say so and change nothing. When Cookbook cannot import the link, Kombu SHALL say so and change nothing.

#### Scenario: Cookbook imports
- **WHEN** the user chooses the import through Cookbook and Cookbook stores the recipe `Linsensuppe`
- **THEN** Kombu syncs and opens the recipe view of `Linsensuppe`

#### Scenario: Name exists
- **WHEN** Cookbook answers that a recipe `Linsensuppe` already exists
- **THEN** Kombu says that Cookbook already has a recipe of that name, and no recipe is changed

#### Scenario: Cookbook fails
- **WHEN** Cookbook cannot read a recipe from the link either
- **THEN** Kombu says that Cookbook could not import the page, and nothing is stored

### Requirement: Import note for a link
The editor of a recipe read from a page SHALL say that the recipe was imported from the page's host and should be checked before saving. As for shared text, it SHALL also say when no servings were found and when neither ingredients nor steps were found. When the recipe was too long to pass to the editor whole and was shortened, the editor SHALL say so.

#### Scenario: Note names the site
- **WHEN** the editor opens with a recipe read from `https://example.org/rezepte/linsensuppe`
- **THEN** it says that the recipe was imported from `example.org` and should be checked

#### Scenario: No servings on the page
- **WHEN** the page's recipe has no yield
- **THEN** the editor says that it found no servings, and the servings field is empty

#### Scenario: Shortened recipe
- **WHEN** the page's recipe is too long to pass to the editor whole
- **THEN** the editor opens with its name and the start of its ingredients and steps, and says that the description or the last steps or ingredients are missing and that it should be compared with the page
