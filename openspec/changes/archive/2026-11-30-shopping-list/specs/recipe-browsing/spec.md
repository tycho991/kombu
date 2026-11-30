# Spec Delta

## MODIFIED Requirements

### Requirement: Recipe list is the start screen
When the user is signed in and the recipes are the area used last, or on the first start, Kombu SHALL open on the recipe list. The list SHALL show every recipe of the local copy except the ones deleted here, each with its thumbnail if it has one, its name and its category. It SHALL update as soon as the local copy changes.

#### Scenario: After the first sync
- **WHEN** the first sync has stored 66 recipes
- **THEN** the list shows 66 entries, each with name and category, and a thumbnail for every recipe with an image

#### Scenario: Recipe without image
- **WHEN** a recipe has no image
- **THEN** its entry shows a neutral placeholder instead of a thumbnail

#### Scenario: Recipe deleted here
- **WHEN** the user deletes a recipe and its deletion is not uploaded yet
- **THEN** the recipe is no longer in the list

#### Scenario: Shopping used last
- **WHEN** the user last used the shopping list and starts Kombu
- **THEN** Kombu opens on the shopping list, and the recipe list is one tap away in the navigation bar

#### Scenario: Recipe added by a sync
- **WHEN** a sync downloads a new recipe while the list is open
- **THEN** the new recipe appears without any action by the user
