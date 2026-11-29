# Spec Delta

## MODIFIED Requirements

### Requirement: Recipe view
Tapping a list entry SHALL open the recipe view. It SHALL show the image, name, category, keywords, description, servings, preparation, cooking and total time, the ingredient lines, the numbered steps and the source link. A field the recipe does not have SHALL be left out without a placeholder. The view SHALL offer to start cooking mode for the recipe.

#### Scenario: Complete recipe
- **WHEN** the user opens a recipe with all fields
- **THEN** the view shows all of them, times in the units of the app language, for example `1 Std. 5 Min.` for `PT1H5M` in German

#### Scenario: Sparse recipe
- **WHEN** the user opens a recipe that has only a name and ingredients without quantities
- **THEN** the view shows the name and the ingredient lines and no empty sections

#### Scenario: Ingredient headings
- **WHEN** an ingredient line is a heading such as `Für die Füllung:`
- **THEN** the view shows it as a heading of the following lines

#### Scenario: Unreadable time
- **WHEN** a recipe's cooking time is not a valid duration
- **THEN** the view shows the value as it is stored

#### Scenario: Start cooking
- **WHEN** the user taps "Cook" in the recipe view
- **THEN** cooking mode opens for that recipe

### Requirement: Scaled servings
The recipe view SHALL let the user change the number of servings when the recipe states how many it makes. The ingredient lines SHALL then show quantities scaled by the new number divided by the stored one, and the steps SHALL show their quantities with a measuring unit scaled the same way. Lines without a quantity at their start SHALL stay as written. Scaling SHALL NOT change the stored recipe.

#### Scenario: Four to six servings
- **WHEN** a recipe for 4 servings has the line `200 g Mehl` and the user sets 6 servings
- **THEN** the line shows `300 g Mehl`

#### Scenario: Stored servings in the same form
- **WHEN** a recipe for 2 servings with the line `1/2 Limette` is shown at 2 servings
- **THEN** the line shows `½ Limette`, in the same form as a scaled quantity

#### Scenario: Quantity in a step
- **WHEN** a recipe for 4 servings has the step `200 g Mehl unterrühren` and the user sets 6 servings
- **THEN** the step shows `300 g Mehl unterrühren`

#### Scenario: Line without quantity
- **WHEN** the user scales a recipe with the line `Salz und Pfeffer`
- **THEN** that line stays as written

#### Scenario: Stored recipe unchanged
- **WHEN** the user scales a recipe and leaves the view
- **THEN** the recipe is not marked as changed, and opening it again shows the stored servings

#### Scenario: No servings stated
- **WHEN** a recipe does not state its servings
- **THEN** the view shows no servings control
