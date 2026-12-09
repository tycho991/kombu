## MODIFIED Requirements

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

## ADDED Requirements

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
